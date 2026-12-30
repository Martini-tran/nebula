package com.nebula.scribe.mcp;

import com.nebula.scribe.dto.ShotTakeDTO;
import com.nebula.scribe.entity.ScribeAiPrompt;
import com.nebula.scribe.mapper.ScribeAiPromptMapper;
import com.nebula.scribe.mcp.protocol.DefaultScribeMcpAccessGuard;
import com.nebula.scribe.mcp.protocol.ScribeMcpConfig;
import com.nebula.scribe.mcp.protocol.ScribeMcpPromptResourceRegistry;
import com.nebula.scribe.mcp.protocol.ScribeMcpToolRegistry;
import com.nebula.scribe.mcp.protocol.ScribeMcpTransport;
import com.nebula.scribe.mcp.provider.DramaStudioMcpToolProvider;
import com.nebula.scribe.mcp.service.ScribeMcpImagePreviewService;
import com.nebula.scribe.mcp.service.ScribeMcpPlotService;
import com.nebula.scribe.mcp.spi.ScribeMcpAccessGuard;
import com.nebula.scribe.mcp.spi.ScribeMcpToolContext;
import com.nebula.scribe.media.ScribeMediaStorageService;
import com.nebula.scribe.service.ScribeCastingService;
import com.nebula.scribe.service.ScribeChapterService;
import com.nebula.scribe.service.ScribeDistributionService;
import com.nebula.scribe.service.ScribeImageService;
import com.nebula.scribe.service.ScribeLoreService;
import com.nebula.scribe.service.ScribePromptService;
import com.nebula.scribe.service.ScribeRelationService;
import com.nebula.scribe.service.ScribeStoryboardService;
import com.nebula.scribe.service.ScribeTimelineService;
import com.nebula.scribe.service.ScribeVolumeService;
import com.nebula.scribe.service.ScribeWorkService;
import com.nebula.scribe.service.impl.ScribePromptServiceImpl;
import com.nebula.scribe.vo.CastingGroupVO;
import com.nebula.scribe.vo.CastingImageVO;
import com.nebula.scribe.vo.ChapterListVO;
import com.nebula.scribe.vo.LoreEntryVO;
import com.nebula.scribe.vo.StoryboardEpisodeVO;
import com.nebula.scribe.vo.StoryboardShotVO;
import com.nebula.scribe.vo.VolumeVO;
import com.nebula.scribe.vo.WorkDetailVO;
import com.nebula.scribe.vo.WorkStyleBibleVO;
import io.modelcontextprotocol.server.McpStatelessSyncServer;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * MCP 多模态审图缩略图、原生 Prompts 与只读 Resources 单元测试
 * 1. 验证 {@code list_casting_groups(includePreview=true)} 与 {@code get_episode_pack(includePreview=true)} 返回压缩 JPEG ImageContent 及对应图注并清洗巨型 DataURI
 * 2. 验证 MCP 协议原生 {@code prompts/list}、{@code prompts/get}、{@code resources/list}、{@code resources/templates/list} 与 {@code resources/read} 全链路
 *
 * @date: 2026-12-27 23:30:00
 * @author xiangqian
 */
class ScribeMcpMultimodalAndPromptResourceTest {

    /**
     * JSON 编解码器
     */
    private final JsonMapper mapper = JsonMapper.builder().build();

    /**
     * Bean 校验器
     */
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private ScribeAiPromptMapper promptMapper;
    private ScribePromptService promptService;
    private ScribeWorkService workService;
    private ScribeVolumeService volumeService;
    private ScribeChapterService chapterService;
    private ScribeLoreService loreService;
    private ScribeRelationService relationService;
    private ScribeTimelineService timelineService;
    private ScribeCastingService castingService;
    private ScribeStoryboardService storyboardService;
    private ScribeDistributionService distributionService;
    private ScribeMediaStorageService mediaStorageService;
    private ScribeImageService imageService;

    private ScribeMcpTransport transport;
    private McpStatelessSyncServer server;

    /**
     * 构造测试用 MCP 服务端（同时挂载 Tools、原生 Prompts 与只读 Resources）
     */
    @BeforeEach
    void setUp() {
        promptMapper = mock(ScribeAiPromptMapper.class);
        when(promptMapper.selectList(any())).thenReturn(List.of());
        promptService = new ScribePromptServiceImpl(promptMapper);

        workService = mock(ScribeWorkService.class);
        volumeService = mock(ScribeVolumeService.class);
        chapterService = mock(ScribeChapterService.class);
        loreService = mock(ScribeLoreService.class);
        relationService = mock(ScribeRelationService.class);
        timelineService = mock(ScribeTimelineService.class);
        castingService = mock(ScribeCastingService.class);
        storyboardService = mock(ScribeStoryboardService.class);
        distributionService = mock(ScribeDistributionService.class);
        mediaStorageService = mock(ScribeMediaStorageService.class);
        imageService = mock(ScribeImageService.class);
        when(imageService.status()).thenReturn(Map.of("enabled", true, "model", "gemini-3.1-flash-image-preview"));

        ScribeMcpPlotService plotService = new ScribeMcpPlotService(
                workService, volumeService, chapterService, loreService,
                relationService, timelineService, castingService, storyboardService);

        ScribeMcpAccessGuard guard = new DefaultScribeMcpAccessGuard(false);
        ScribeMcpToolContext ctx = new ScribeMcpToolContext(mapper, validator, guard);
        ScribeMcpImagePreviewService previewService = new ScribeMcpImagePreviewService();

        DramaStudioMcpToolProvider dramaProvider = new DramaStudioMcpToolProvider(
                castingService, storyboardService, distributionService, chapterService,
                timelineService, plotService, mediaStorageService, previewService);

        ScribeMcpToolRegistry toolRegistry = new ScribeMcpToolRegistry(List.of(dramaProvider), ctx, guard);
        ScribeMcpPromptResourceRegistry promptResourceRegistry = new ScribeMcpPromptResourceRegistry(
                promptService, workService, volumeService, chapterService, loreService,
                castingService, imageService, ctx, guard);

        ScribeMcpConfig config = new ScribeMcpConfig();
        transport = config.scribeMcpTransport();
        server = config.scribeMcpServer(transport, toolRegistry, promptResourceRegistry);
    }

    /**
     * 释放测试 MCP 服务端实例
     */
    @AfterEach
    void tearDown() {
        if (server != null) {
            server.close();
        }
    }

    /**
     * 验证 initialize 握手声明 tools、prompts、resources 三大能力
     */
    @Test
    void initializeAdvertisesToolsPromptsAndResourcesCapabilities() throws Exception {
        ResponseEntity<String> resp = transport.handle("""
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{
                  "protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"multimodal-test","version":"1.0"}
                }}
                """);
        assertEquals(HttpStatus.OK, resp.getStatusCode());
        JsonNode result = mapper.readTree(resp.getBody()).at("/result");
        assertTrue(result.at("/capabilities/tools").isObject());
        assertTrue(result.at("/capabilities/prompts").isObject());
        assertTrue(result.at("/capabilities/resources").isObject());
        assertTrue(result.at("/instructions").asString().contains("includePreview=true"));
    }

    /**
     * 验证 list_casting_groups(includePreview=true) 返回压缩 JPEG 缩略图与图注并剥离 JSON 中的巨型 DataURI
     */
    @Test
    void listCastingGroupsIncludePreviewReturnsCompressedJpegImageContent() throws Exception {
        String dataUri1 = createTestPngDataUri(1200, 800, Color.BLUE);
        String dataUri2 = createTestPngDataUri(900, 1200, Color.ORANGE);

        CastingImageVO img1 = new CastingImageVO();
        img1.setId("501");
        img1.setRole("front");
        img1.setLabel("正脸锚点");
        img1.setUrl(dataUri1);
        img1.setIsPrimary(true);

        CastingImageVO img2 = new CastingImageVO();
        img2.setId("502");
        img2.setRole("full_body");
        img2.setLabel("全身立绘");
        img2.setUrl(dataUri2);
        img2.setIsPrimary(false);

        CastingGroupVO group = new CastingGroupVO();
        group.setId("301");
        group.setCharacterId(11L);
        group.setName("黑衣常服");
        group.setImages(List.of(img1, img2));
        when(castingService.listGroups(6L, null)).thenReturn(List.of(group));

        ResponseEntity<String> resp = transport.handle("""
                {"jsonrpc":"2.0","id":10,"method":"tools/call","params":{
                  "name":"list_casting_groups",
                  "arguments":{
                    "workId":"6",
                    "groupId":"301",
                    "includePreview":true,
                    "maxEdge":320
                  }
                }}
                """);

        assertEquals(HttpStatus.OK, resp.getStatusCode());
        JsonNode result = mapper.readTree(resp.getBody()).at("/result");
        assertFalse(result.path("isError").asBoolean());
        JsonNode contents = result.path("content");
        // 1 JSON + 2 * (caption + image) = 5 blocks
        assertEquals(5, contents.size());

        JsonNode jsonPayload = mapper.readTree(contents.get(0).path("text").asString());
        assertEquals(2, jsonPayload.at("/previewSummary/returnedImages").asInt());
        assertEquals("<omitted-data-uri-see-image-content>",
                jsonPayload.at("/groups/0/images/0/url").asString());

        assertTrue(contents.get(1).path("text").asString().contains("imageId=501"));
        assertTrue(contents.get(1).path("text").asString().contains("isPrimary=true"));

        JsonNode imageBlock1 = contents.get(2);
        assertEquals("image", imageBlock1.path("type").asString());
        assertEquals("image/jpeg", imageBlock1.path("mimeType").asString());
        BufferedImage decoded1 = ImageIO.read(new ByteArrayInputStream(
                Base64.getDecoder().decode(imageBlock1.path("data").asString())));
        assertNotNull(decoded1);
        assertEquals(320, decoded1.getWidth());

        assertTrue(contents.get(3).path("text").asString().contains("imageId=502"));
        assertEquals("image", contents.get(4).path("type").asString());
    }

    /**
     * 验证 get_episode_pack(includePreview=true, shotId=...) 默认展开该镜全部 Take 供多模态对比选主图
     */
    @Test
    void getEpisodePackIncludePreviewWithShotIdReturnsAllTakesForComparison() throws Exception {
        ShotTakeDTO take1 = new ShotTakeDTO();
        take1.setId("take-1");
        take1.setKind("keyframe");
        take1.setLabel("Take 1 · 初版");
        take1.setImageUrl(createTestPngDataUri(800, 1200, Color.DARK_GRAY));
        take1.setModel("rova/gemini");
        take1.setSelected(true);

        ShotTakeDTO take2 = new ShotTakeDTO();
        take2.setId("take-2");
        take2.setKind("keyframe");
        take2.setLabel("Take 2 · 精修版");
        take2.setImageUrl(createTestPngDataUri(800, 1200, Color.MAGENTA));
        take2.setModel("rova/gemini");
        take2.setSelected(false);

        StoryboardShotVO s1 = new StoryboardShotVO();
        s1.setId("301");
        s1.setDurationSec(4);
        s1.setVisualAction("雨夜推门");
        s1.setTakes(List.of(take1, take2));

        ShotTakeDTO otherTake = new ShotTakeDTO();
        otherTake.setId("take-other");
        otherTake.setKind("keyframe");
        otherTake.setImageUrl(createTestPngDataUri(600, 600, Color.GREEN));
        otherTake.setSelected(true);

        StoryboardShotVO s2 = new StoryboardShotVO();
        s2.setId("302");
        s2.setDurationSec(5);
        s2.setVisualAction("特写怀表");
        s2.setTakes(List.of(otherTake));

        StoryboardEpisodeVO ep = new StoryboardEpisodeVO();
        ep.setId("201");
        ep.setTitle("第1集 子时典当");
        ep.setShots(List.of(s1, s2));

        when(storyboardService.listEpisodes(6L)).thenReturn(List.of(ep));
        when(castingService.getStyleBible(6L)).thenReturn(new WorkStyleBibleVO());
        when(castingService.listVoices(6L)).thenReturn(List.of());

        ResponseEntity<String> resp = transport.handle("""
                {"jsonrpc":"2.0","id":11,"method":"tools/call","params":{
                  "name":"get_drama_context",
                  "arguments":{
                    "workId":"6",
                    "episodeId":"201",
                    "shotId":"301",
                    "includePreview":true,
                    "maxEdge":300
                  }
                }}
                """);

        assertEquals(HttpStatus.OK, resp.getStatusCode());
        JsonNode result = mapper.readTree(resp.getBody()).at("/result");
        assertFalse(result.path("isError").asBoolean());
        JsonNode contents = result.path("content");
        // 1 JSON + 2 * (caption + image) = 5 blocks（仅返回 shotId=301 的 2 个 Take，不包含 s2）
        assertEquals(5, contents.size());

        JsonNode packJson = mapper.readTree(contents.get(0).path("text").asString());
        assertEquals(2, packJson.at("/previewSummary/returnedImages").asInt());
        assertTrue(packJson.at("/previewSummary/allTakes").asBoolean());
        assertEquals("301", packJson.at("/previewSummary/shotIdFilter").asString());
        assertEquals("<omitted-data-uri-see-image-content>",
                packJson.at("/episode/shots/0/takes/0/imageUrl").asString());

        assertTrue(contents.get(1).path("text").asString().contains("S01 (shotId=301)"));
        assertTrue(contents.get(1).path("text").asString().contains("takeId=take-1"));
        assertEquals("image", contents.get(2).path("type").asString());

        assertTrue(contents.get(3).path("text").asString().contains("takeId=take-2"));
        assertTrue(contents.get(3).path("text").asString().contains("takeIndex=2"));
        assertEquals("image", contents.get(4).path("type").asString());

        // 验证默认不传 includePreview 时仍只返回纯文本 JSON（向后兼容）
        ResponseEntity<String> plainResp = transport.handle("""
                {"jsonrpc":"2.0","id":12,"method":"tools/call","params":{
                  "name":"get_drama_context",
                  "arguments":{"workId":"6","episodeId":"201"}
                }}
                """);
        JsonNode plainContents = mapper.readTree(plainResp.getBody()).at("/result/content");
        assertEquals(1, plainContents.size());
        assertEquals("text", plainContents.get(0).path("type").asString());
    }

    /**
     * 验证原生 MCP prompts/list 与 prompts/get（含数据库实时覆盖与变量渲染）
     */
    @Test
    void nativePromptsListAndGetRenderLiveTemplates() throws Exception {
        ResponseEntity<String> listResp = transport.handle("""
                {"jsonrpc":"2.0","id":20,"method":"prompts/list","params":{}}
                """);
        assertEquals(HttpStatus.OK, listResp.getStatusCode());
        JsonNode prompts = mapper.readTree(listResp.getBody()).at("/result/prompts");
        assertTrue(prompts.size() >= 9);

        boolean hasSplit = false;
        boolean hasReview = false;
        for (JsonNode p : prompts) {
            if ("scribe.storyboard.split".equals(p.path("name").asString())) {
                hasSplit = true;
            }
            if ("scribe.review.consistency".equals(p.path("name").asString())) {
                hasReview = true;
            }
        }
        assertTrue(hasSplit);
        assertTrue(hasReview);

        // 模拟运行时在 ai_prompt 表中热更新 scribe.image.casting.character，prompts/get 应实时生效
        ScribeAiPrompt liveDbPrompt = new ScribeAiPrompt();
        liveDbPrompt.setId(77L);
        liveDbPrompt.setPromptCode("scribe.image.casting.character");
        liveDbPrompt.setName("热更新定妆提示词");
        liveDbPrompt.setRole("user");
        liveDbPrompt.setContent("电影质感定妆照：角色={{character_name}}，画幅={{aspect_ratio}}");
        liveDbPrompt.setRemark("实时数据库覆盖版");
        when(promptMapper.selectOne(any())).thenReturn(liveDbPrompt);

        ResponseEntity<String> getResp = transport.handle("""
                {"jsonrpc":"2.0","id":21,"method":"prompts/get","params":{
                  "name":"scribe.image.casting.character",
                  "arguments":{"character_name":"林舟","aspect_ratio":"9:16"}
                }}
                """);
        assertEquals(HttpStatus.OK, getResp.getStatusCode());
        JsonNode getResult = mapper.readTree(getResp.getBody()).at("/result");
        assertEquals("实时数据库覆盖版", getResult.path("description").asString());
        assertEquals("user", getResult.at("/messages/0/role").asString());
        assertEquals("电影质感定妆照：角色=林舟，画幅=9:16",
                getResult.at("/messages/0/content/text").asString());
    }

    /**
     * 验证原生 MCP 只读 resources/list、resources/templates/list 与 resources/read
     */
    @Test
    void nativeReadOnlyResourcesAndTemplatesWorkEndToEnd() throws Exception {
        // 1. resources/list
        ResponseEntity<String> resListResp = transport.handle("""
                {"jsonrpc":"2.0","id":30,"method":"resources/list","params":{}}
                """);
        assertEquals(HttpStatus.OK, resListResp.getStatusCode());
        JsonNode resources = mapper.readTree(resListResp.getBody()).at("/result/resources");
        assertEquals(2, resources.size());

        // 2. resources/templates/list
        ResponseEntity<String> tplListResp = transport.handle("""
                {"jsonrpc":"2.0","id":31,"method":"resources/templates/list","params":{}}
                """);
        assertEquals(HttpStatus.OK, tplListResp.getStatusCode());
        JsonNode templates = mapper.readTree(tplListResp.getBody()).at("/result/resourceTemplates");
        assertEquals(2, templates.size());

        // 3. read scribe://capabilities
        ResponseEntity<String> capResp = transport.handle("""
                {"jsonrpc":"2.0","id":32,"method":"resources/read","params":{"uri":"scribe://capabilities"}}
                """);
        assertEquals(HttpStatus.OK, capResp.getStatusCode());
        JsonNode capJson = mapper.readTree(mapper.readTree(capResp.getBody()).at("/result/contents/0/text").asString());
        assertTrue(capJson.at("/multimodalPreview/enabled").asBoolean());
        assertTrue(capJson.at("/imageGeneration/enabled").asBoolean());

        // 4. read scribe://prompts
        ResponseEntity<String> promptsResResp = transport.handle("""
                {"jsonrpc":"2.0","id":33,"method":"resources/read","params":{"uri":"scribe://prompts"}}
                """);
        assertEquals(HttpStatus.OK, promptsResResp.getStatusCode());
        JsonNode promptsResJson = mapper.readTree(
                mapper.readTree(promptsResResp.getBody()).at("/result/contents/0/text").asString());
        assertTrue(promptsResJson.path("count").asInt() >= 9);

        // 5. read scribe://prompts/{promptCode}
        when(promptMapper.selectOne(any())).thenReturn(null);
        ResponseEntity<String> promptDetailResp = transport.handle("""
                {"jsonrpc":"2.0","id":34,"method":"resources/read","params":{"uri":"scribe://prompts/scribe.storyboard.split"}}
                """);
        assertEquals(HttpStatus.OK, promptDetailResp.getStatusCode());
        JsonNode promptDetailNode = mapper.readTree(promptDetailResp.getBody()).at("/result/contents/0");
        assertEquals("text/markdown", promptDetailNode.path("mimeType").asString());
        assertTrue(promptDetailNode.path("text").asString().contains("黄金钩子"));

        // 6. read scribe://works/{workId}/bible
        WorkDetailVO work = new WorkDetailVO();
        work.setId(6L);
        work.setTitle("子时典当行");
        when(workService.detail(6L)).thenReturn(work);
        when(volumeService.list(6L)).thenReturn(List.of(new VolumeVO()));
        when(chapterService.list(6L)).thenReturn(List.of(new ChapterListVO()));
        when(castingService.getStyleBible(6L)).thenReturn(new WorkStyleBibleVO());
        when(castingService.listVoices(6L)).thenReturn(List.of());
        LoreEntryVO pinned = new LoreEntryVO();
        pinned.setId(10L);
        pinned.setName("林舟");
        pinned.setPinned(true);
        when(loreService.list(6L, null)).thenReturn(List.of(pinned));
        when(loreService.detail(6L, 10L)).thenReturn(pinned);

        ResponseEntity<String> bibleResp = transport.handle("""
                {"jsonrpc":"2.0","id":35,"method":"resources/read","params":{"uri":"scribe://works/6/bible"}}
                """);
        assertEquals(HttpStatus.OK, bibleResp.getStatusCode());
        JsonNode bibleJson = mapper.readTree(
                mapper.readTree(bibleResp.getBody()).at("/result/contents/0/text").asString());
        assertEquals("子时典当行", bibleJson.at("/work/title").asString());
        assertEquals("林舟", bibleJson.at("/pinnedLore/0/name").asString());
    }

    /**
     * 构造内存中真实 PNG 图片的 DataURI（供缩略图解码与缩放测试）
     *
     * @param width  图片宽度
     * @param height 图片高度
     * @param color  填充颜色
     * @return PNG DataURI
     * @throws Exception 编码失败时抛出
     */
    private static String createTestPngDataUri(int width, int height, Color color) throws Exception {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setColor(color);
            g.fillRect(0, 0, width, height);
            g.setColor(Color.WHITE);
            g.fillOval(width / 4, height / 4, width / 2, height / 2);
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(baos.toByteArray());
    }
}
