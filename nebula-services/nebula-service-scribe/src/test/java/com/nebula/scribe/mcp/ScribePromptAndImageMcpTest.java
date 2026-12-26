package com.nebula.scribe.mcp;

import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.CastingImagesBatchAddRequest;
import com.nebula.scribe.dto.ImageGenerateRequest;
import com.nebula.scribe.dto.ShotCharacterBindingDTO;
import com.nebula.scribe.dto.ShotTakeDTO;
import com.nebula.scribe.entity.ScribeAiPrompt;
import com.nebula.scribe.mapper.ScribeAiPromptMapper;
import com.nebula.scribe.mcp.protocol.DefaultScribeMcpAccessGuard;
import com.nebula.scribe.mcp.protocol.ScribeMcpConfig;
import com.nebula.scribe.mcp.protocol.ScribeMcpToolRegistry;
import com.nebula.scribe.mcp.protocol.ScribeMcpTransport;
import com.nebula.scribe.mcp.provider.ImagePromptMcpToolProvider;
import com.nebula.scribe.mcp.service.ScribeMcpPlotService;
import com.nebula.scribe.mcp.spi.ScribeMcpAccessGuard;
import com.nebula.scribe.mcp.spi.ScribeMcpToolContext;
import com.nebula.scribe.service.ScribeCastingService;
import com.nebula.scribe.service.ScribeDistributionService;
import com.nebula.scribe.service.ScribeImageService;
import com.nebula.scribe.service.ScribePromptService;
import com.nebula.scribe.service.ScribeStoryboardService;
import com.nebula.scribe.service.impl.ScribePromptServiceImpl;
import com.nebula.scribe.vo.CastingGroupVO;
import com.nebula.scribe.vo.CastingImageVO;
import com.nebula.scribe.vo.ImageGenerateResultVO;
import com.nebula.scribe.vo.StoryboardEpisodeVO;
import com.nebula.scribe.vo.StoryboardShotVO;
import io.modelcontextprotocol.server.McpStatelessSyncServer;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 公共提示词库与站内 AI 生图 MCP 工具单元测试
 * 1. 验证 {@code ai_prompt} 共享表查询、内置模板兜底、占位符渲染及 {@code scribe.*} 写前缀保护
 * 2. 验证 Codex 经 MCP 调用 {@code get_image_generation_capability}、{@code generate_casting_image} 与 {@code generate_storyboard_keyframe} 的端到端闭环
 *
 * @date: 2026-12-26 19:16:00
 * @author xiangqian
 */
class ScribePromptAndImageMcpTest {

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private ScribeAiPromptMapper promptMapper;
    private ScribePromptService promptService;
    private ScribeImageService imageService;
    private ScribeCastingService castingService;
    private ScribeStoryboardService storyboardService;
    private ScribeMcpPlotService plotService;
    private ScribeDistributionService distributionService;

    private ScribeMcpTransport transport;
    private McpStatelessSyncServer server;

    @BeforeEach
    void setUp() {
        promptMapper = mock(ScribeAiPromptMapper.class);
        promptService = new ScribePromptServiceImpl(promptMapper);
        imageService = mock(ScribeImageService.class);
        castingService = mock(ScribeCastingService.class);
        storyboardService = mock(ScribeStoryboardService.class);
        plotService = mock(ScribeMcpPlotService.class);
        distributionService = mock(ScribeDistributionService.class);

        ScribeMcpAccessGuard guard = new DefaultScribeMcpAccessGuard(false);
        ScribeMcpToolContext ctx = new ScribeMcpToolContext(mapper, validator, guard);
        ImagePromptMcpToolProvider provider = new ImagePromptMcpToolProvider(
                promptService, imageService, castingService, storyboardService, plotService, distributionService);
        ScribeMcpToolRegistry registry = new ScribeMcpToolRegistry(List.of(provider), ctx, guard);
        ScribeMcpConfig config = new ScribeMcpConfig();
        transport = config.scribeMcpTransport();
        server = config.scribeMcpServer(transport, registry);
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void promptServiceMergesDatabaseAndRendersVariables() {
        ScribeAiPrompt dbOverride = new ScribeAiPrompt();
        dbOverride.setId(99L);
        dbOverride.setPromptCode("scribe.image.casting.character");
        dbOverride.setName("自定义人物定妆模板");
        dbOverride.setRole("user");
        dbOverride.setContent("国漫电影风 {{character_name}}，画幅 {{aspect_ratio}}");
        when(promptMapper.selectList(any())).thenReturn(List.of(dbOverride));
        when(promptMapper.selectOne(any())).thenReturn(dbOverride);

        List<Map<String, Object>> list = promptService.listTemplates(null, null);
        assertTrue(list.size() >= 7);
        Map<String, Object> matched = list.stream()
                .filter(i -> "scribe.image.casting.character".equals(i.get("promptCode")))
                .findFirst()
                .orElseThrow();
        assertEquals("database", matched.get("source"));
        assertEquals("自定义人物定妆模板", matched.get("name"));

        Map<String, Object> rendered = promptService.getAndRender(
                "scribe.image.casting.character",
                Map.of("character_name", "沈砚", "aspect_ratio", "9:16"));
        assertEquals("国漫电影风 沈砚，画幅 9:16", rendered.get("renderedContent"));

        // 拒绝写入非 scribe. 前缀提示词
        assertThrows(BizException.class, () -> promptService.saveTemplate(
                "blog.system", "越权模板", "system", "hello", null, null));
    }

    @Test
    void mcpGenerateCastingImageWithReferenceAnchorPersistsWithoutBase64Bloat() throws Exception {
        CastingImageVO anchor = new CastingImageVO();
        anchor.setId("501");
        anchor.setUrl("data:image/png;base64,ANCHOR");
        anchor.setIsPrimary(true);

        CastingGroupVO existingGroup = new CastingGroupVO();
        existingGroup.setId("301");
        existingGroup.setName("常服定妆");
        existingGroup.setAspectRatio("9:16");
        existingGroup.setImages(List.of(anchor));

        CastingImageVO newImg = new CastingImageVO();
        newImg.setId("502");
        newImg.setUrl("data:image/png;base64,GENERATED_FULL");
        CastingGroupVO updatedGroup = new CastingGroupVO();
        updatedGroup.setId("301");
        updatedGroup.setName("常服定妆");
        updatedGroup.setImages(List.of(anchor, newImg));

        when(castingService.listGroups(7L, null)).thenReturn(List.of(existingGroup));
        when(castingService.addImages(eq(7L), eq(301L), any(CastingImagesBatchAddRequest.class)))
                .thenReturn(updatedGroup);

        ImageGenerateResultVO genRes = new ImageGenerateResultVO();
        genRes.setUrl("data:image/png;base64,GENERATED_FULL");
        genRes.setMode("i2i");
        genRes.setProvider("rova");
        genRes.setWidth(948);
        genRes.setHeight(1659);
        genRes.setSize("1024x1792");
        genRes.setCostMs(34200L);
        when(imageService.generate(any(ImageGenerateRequest.class))).thenReturn(genRes);

        JsonNode payload = callTool("generate_casting_image", Map.of(
                "workId", "7",
                "groupId", "301",
                "role", "full_body",
                "prompt", "参考上传的正脸定妆图，生成正面全身立绘",
                "referenceImageIds", List.of("501")
        ));

        ArgumentCaptor<ImageGenerateRequest> genCaptor = ArgumentCaptor.forClass(ImageGenerateRequest.class);
        verify(imageService).generate(genCaptor.capture());
        assertEquals(List.of("data:image/png;base64,ANCHOR"), genCaptor.getValue().getReferenceImages());

        assertEquals("502", payload.get("imageId").asString());
        assertEquals("i2i", payload.get("mode").asString());
        assertEquals(1, payload.get("referenceCountUsed").asInt());
        assertFalse(payload.has("url"));
    }

    @Test
    void mcpGenerateStoryboardKeyframeAutoAttachesBoundCastingReferences() throws Exception {
        CastingImageVO charImg = new CastingImageVO();
        charImg.setId("501");
        charImg.setUrl("data:image/png;base64,CHAR_ANCHOR");
        charImg.setIsPrimary(true);

        CastingGroupVO charGroup = new CastingGroupVO();
        charGroup.setId("301");
        charGroup.setCharacterId(11L);
        charGroup.setIsDefault(true);
        charGroup.setImages(List.of(charImg));

        ShotCharacterBindingDTO binding = new ShotCharacterBindingDTO();
        binding.setCharacterId(11L);
        binding.setGroupId("301");

        StoryboardShotVO shot = new StoryboardShotVO();
        shot.setId("801");
        shot.setCharacterBindings(List.of(binding));

        StoryboardEpisodeVO ep = new StoryboardEpisodeVO();
        ep.setId("701");
        ep.setAspectRatio("9:16");
        ep.setShots(List.of(shot));

        when(storyboardService.listEpisodes(7L)).thenReturn(List.of(ep));
        when(castingService.listGroups(7L, null)).thenReturn(List.of(charGroup));

        ImageGenerateResultVO genRes = new ImageGenerateResultVO();
        genRes.setUrl("data:image/png;base64,SHOT_FRAME");
        genRes.setMode("i2i");
        genRes.setProvider("rova");
        genRes.setWidth(948);
        genRes.setHeight(1659);
        genRes.setSize("1024x1792");
        genRes.setCostMs(36100L);
        when(imageService.generate(any(ImageGenerateRequest.class))).thenReturn(genRes);

        ShotTakeDTO appendedTake = new ShotTakeDTO();
        appendedTake.setId("take-abc");
        StoryboardShotVO updatedShot = new StoryboardShotVO();
        updatedShot.setId("801");
        updatedShot.setStatus("keyframe_ready");
        updatedShot.setTakes(List.of(appendedTake));
        when(plotService.appendShotTake(eq(7L), eq(701L), eq(801L), any(ShotTakeDTO.class), eq(true), eq(null)))
                .thenReturn(updatedShot);

        JsonNode payload = callTool("generate_storyboard_keyframe", Map.of(
                "workId", "7",
                "episodeId", "701",
                "shotId", "801",
                "prompt", "雪夜山门低机位仰拍，主角拔剑回眸"
        ));

        ArgumentCaptor<ImageGenerateRequest> genCaptor = ArgumentCaptor.forClass(ImageGenerateRequest.class);
        verify(imageService).generate(genCaptor.capture());
        assertEquals(List.of("data:image/png;base64,CHAR_ANCHOR"), genCaptor.getValue().getReferenceImages());

        assertEquals("take-abc", payload.get("takeId").asString());
        assertEquals("keyframe_ready", payload.get("shotStatus").asString());
        assertEquals(1, payload.get("referenceCountUsed").asInt());
    }

    private JsonNode callTool(String name, Map<String, Object> arguments) throws Exception {
        String reqBody = mapper.writeValueAsString(Map.of(
                "jsonrpc", "2.0",
                "id", 1,
                "method", "tools/call",
                "params", Map.of("name", name, "arguments", arguments)
        ));
        ResponseEntity<String> resp = transport.handle(reqBody);
        assertEquals(200, resp.getStatusCode().value());
        JsonNode root = mapper.readTree(resp.getBody());
        JsonNode result = root.path("result");
        assertFalse(result.path("isError").asBoolean(false), "工具执行报错: " + result);
        return mapper.readTree(result.path("content").get(0).path("text").asString());
    }
}
