package com.nebula.scribe.mcp;

import com.nebula.scribe.dto.CastingImageUpdateRequest;
import com.nebula.scribe.dto.ChapterCreateRequest;
import com.nebula.scribe.dto.ChapterSaveRequest;
import com.nebula.scribe.dto.LoreRelationSaveRequest;
import com.nebula.scribe.dto.LoreSaveRequest;
import com.nebula.scribe.dto.ShotTakeDTO;
import com.nebula.scribe.dto.StoryboardShotsSaveRequest;
import com.nebula.scribe.dto.TimelineEventSaveRequest;
import com.nebula.scribe.dto.VolumeSaveRequest;
import com.nebula.scribe.dto.WorkCreateRequest;
import com.nebula.scribe.mcp.protocol.DefaultScribeMcpAccessGuard;
import com.nebula.scribe.mcp.protocol.ScribeMcpConfig;
import com.nebula.scribe.mcp.protocol.ScribeMcpToolRegistry;
import com.nebula.scribe.mcp.protocol.ScribeMcpTransport;
import com.nebula.scribe.mcp.provider.DramaStudioMcpToolProvider;
import com.nebula.scribe.mcp.provider.LoreTimelineMcpToolProvider;
import com.nebula.scribe.mcp.provider.PlotUploadMcpToolProvider;
import com.nebula.scribe.mcp.provider.WorkChapterMcpToolProvider;
import com.nebula.scribe.mcp.service.ScribeMcpPlotService;
import com.nebula.scribe.mcp.spi.ScribeMcpAccessGuard;
import com.nebula.scribe.mcp.spi.ScribeMcpInputSchema;
import com.nebula.scribe.mcp.spi.ScribeMcpScopes;
import com.nebula.scribe.mcp.spi.ScribeMcpToolContext;
import com.nebula.scribe.mcp.spi.ScribeMcpToolKind;
import com.nebula.scribe.mcp.spi.ScribeMcpToolProvider;
import com.nebula.scribe.mcp.spi.ScribeMcpToolSpec;
import com.nebula.scribe.mcp.vo.ScribeMcpCatalogVO;
import com.nebula.scribe.media.ScribeMediaStorageService;
import com.nebula.scribe.service.ScribeCastingService;
import com.nebula.scribe.service.ScribeChapterService;
import com.nebula.scribe.service.ScribeDistributionService;
import com.nebula.scribe.service.ScribeLoreService;
import com.nebula.scribe.service.ScribeRelationService;
import com.nebula.scribe.service.ScribeStoryboardService;
import com.nebula.scribe.service.ScribeTimelineService;
import com.nebula.scribe.service.ScribeVolumeService;
import com.nebula.scribe.service.ScribeWorkService;
import com.nebula.scribe.vo.CastingGroupVO;
import com.nebula.scribe.vo.CastingImageVO;
import com.nebula.scribe.vo.ChapterDetailVO;
import com.nebula.scribe.vo.LoreEntryVO;
import com.nebula.scribe.vo.LoreRelationVO;
import com.nebula.scribe.vo.ScribeMediaUploadVO;
import com.nebula.scribe.vo.StoryboardEpisodeVO;
import com.nebula.scribe.vo.StoryboardShotVO;
import com.nebula.scribe.vo.TimelineEventVO;
import com.nebula.scribe.vo.VolumeVO;
import com.nebula.scribe.vo.WorkListVO;
import io.modelcontextprotocol.server.McpStatelessSyncServer;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 写作台 MCP 服务端全链路单元测试
 * 1. 验证 MCP 协议初始化、列工具、通知 202、自定义 {@link ScribeMcpToolProvider} SPI 扩展与目录视图生成
 * 2. 验证本地 AI 剧情包一键上传（名称自动解析）、防误覆盖守卫、单镜抽卡回写及权限守卫可插拔切换
 *
 * @date: 2026-12-26 18:00:00
 * @author xiangqian
 */
class ScribeMcpServerTest {

    /**
     * 测试用 JsonMapper
     */
    private final JsonMapper mapper = JsonMapper.builder().build();

    /**
     * Bean Validation 校验器
     */
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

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

    private ScribeMcpTransport transport;
    private McpStatelessSyncServer server;
    private ScribeMcpToolRegistry registry;

    /**
     * 装配完整 MCP 服务端（使用默认不区分细粒度权限的访问守卫）
     */
    @BeforeEach
    void setUp() {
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

        ScribeMcpPlotService plotService = new ScribeMcpPlotService(
                workService, volumeService, chapterService, loreService,
                relationService, timelineService, castingService, storyboardService);

        ScribeMcpAccessGuard openGuard = new DefaultScribeMcpAccessGuard(false);
        ScribeMcpToolContext ctx = new ScribeMcpToolContext(mapper, validator, openGuard);

        List<ScribeMcpToolProvider> providers = List.of(
                new WorkChapterMcpToolProvider(workService, volumeService, chapterService, loreService, castingService, plotService),
                new PlotUploadMcpToolProvider(plotService),
                new LoreTimelineMcpToolProvider(loreService, relationService, timelineService),
                new DramaStudioMcpToolProvider(
                        castingService, storyboardService, distributionService, chapterService, timelineService,
                        plotService, mediaStorageService));

        registry = new ScribeMcpToolRegistry(providers, ctx, openGuard);
        ScribeMcpConfig config = new ScribeMcpConfig();
        transport = config.scribeMcpTransport();
        server = config.scribeMcpServer(transport, registry);
    }

    /**
     * 关闭无状态 MCP 服务端实例
     */
    @AfterEach
    void tearDown() {
        if (server != null) {
            server.close();
        }
    }

    /**
     * 验证 initialize、notifications/initialized 与 tools/list 完整协议流程及目录同步
     */
    @Test
    void protocolLifecycleAndCatalogExposeAllRegisteredTools() throws Exception {
        ResponseEntity<String> initResp = transport.handle("""
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{
                  "protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"test","version":"1.0"}
                }}
                """);
        assertEquals(HttpStatus.OK, initResp.getStatusCode());
        JsonNode initJson = mapper.readTree(initResp.getBody());
        assertEquals("nebula-scribe", initJson.at("/result/serverInfo/name").asString());
        assertTrue(initJson.at("/result/instructions").asString().contains("upload_plot_package"));

        ResponseEntity<String> notifResp = transport.handle("""
                {"jsonrpc":"2.0","method":"notifications/initialized"}
                """);
        assertEquals(HttpStatus.ACCEPTED, notifResp.getStatusCode());

        ResponseEntity<String> listResp = transport.handle("""
                {"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}
                """);
        assertEquals(HttpStatus.OK, listResp.getStatusCode());
        JsonNode tools = mapper.readTree(listResp.getBody()).at("/result/tools");
        assertEquals(14, tools.size());

        ScribeMcpCatalogVO catalog = registry.buildCatalog(
                ScribeMcpConfig.SERVER_NAME, ScribeMcpConfig.SERVER_VERSION,
                ScribeMcpConfig.ENDPOINT_PATH, ScribeMcpConfig.INSTRUCTIONS);
        assertEquals(14, catalog.getTotalTools());
        assertFalse(catalog.isScopeEnforced());
        assertEquals(4, catalog.getGroups().size());
    }

    /**
     * 验证本地 AI 一键上传完整剧情包：自动建书建卷建章、按名称解析关系网与时间线 ID
     */
    @Test
    void uploadPlotPackageCreatesWorkAndResolvesNamesToIds() throws Exception {
        WorkListVO createdWork = new WorkListVO();
        createdWork.setId(88L);
        createdWork.setTitle("霜降镇妖录");
        when(workService.create(any(WorkCreateRequest.class))).thenReturn(createdWork);
        when(chapterService.list(88L)).thenReturn(List.of());
        when(loreService.list(88L, null)).thenReturn(List.of());

        VolumeVO vol = new VolumeVO();
        vol.setId(10L);
        vol.setTitle("第一卷");
        when(volumeService.create(eq(88L), any(VolumeSaveRequest.class))).thenReturn(vol);

        ChapterDetailVO ch = new ChapterDetailVO();
        ch.setId(101L);
        ch.setTitle("第1章 雨夜来客");
        ch.setRevision(1L);
        when(chapterService.create(eq(88L), any(ChapterCreateRequest.class))).thenReturn(ch);
        when(chapterService.save(eq(88L), eq(101L), any(ChapterSaveRequest.class))).thenReturn(ch);

        AtomicLong loreSeq = new AtomicLong(500L);
        when(loreService.create(eq(88L), any(LoreSaveRequest.class))).thenAnswer(inv -> {
            LoreSaveRequest req = inv.getArgument(1);
            LoreEntryVO vo = new LoreEntryVO();
            vo.setId(loreSeq.incrementAndGet());
            vo.setName(req.getName());
            vo.setKind(req.getKind());
            return vo;
        });
        when(relationService.create(eq(88L), any(LoreRelationSaveRequest.class))).thenReturn(new LoreRelationVO());
        when(timelineService.create(eq(88L), any(TimelineEventSaveRequest.class))).thenReturn(new TimelineEventVO());

        ResponseEntity<String> resp = transport.handle("""
                {"jsonrpc":"2.0","id":3,"method":"tools/call","params":{
                  "name":"upload_plot_package",
                  "arguments":{
                    "work":{"title":"霜降镇妖录","genre":"古风悬疑"},
                    "volumes":[{
                      "title":"第一卷",
                      "chapters":[{"title":"第1章 雨夜来客","content":"雨落如注","status":"drafting"}]
                    }],
                    "lore":[
                      {"kind":"character","name":"沈砚","pinned":true},
                      {"kind":"character","name":"苏晚晴"}
                    ],
                    "relations":[
                      {"sourceName":"沈砚","targetName":"苏晚晴","label":"旧识","category":"ally"}
                    ],
                    "timeline":[
                      {"timeLabel":"子时","title":"当铺截杀","track":"main","chapterTitle":"第1章 雨夜来客","loreNames":["沈砚"]}
                    ]
                  }
                }}
                """);

        assertEquals(HttpStatus.OK, resp.getStatusCode());
        JsonNode result = mapper.readTree(resp.getBody()).at("/result");
        assertFalse(result.path("isError").asBoolean());
        JsonNode payload = mapper.readTree(result.at("/content/0/text").asString());
        assertEquals("88", payload.path("workId").asString());
        assertEquals(1, payload.path("chaptersCreated").asInt());
        assertEquals(2, payload.path("loreCreated").asInt());
        assertEquals(1, payload.path("relationsCreated").asInt());
        assertEquals(1, payload.path("timelineCreated").asInt());
        assertEquals("/works/88", payload.path("previewPath").asString());

        // 验证关系网与时间线解析到了真实自增 ID
        ArgumentCaptor<LoreRelationSaveRequest> relCaptor = ArgumentCaptor.forClass(LoreRelationSaveRequest.class);
        verify(relationService).create(eq(88L), relCaptor.capture());
        assertEquals(501L, relCaptor.getValue().getSourceId());
        assertEquals(502L, relCaptor.getValue().getTargetId());

        ArgumentCaptor<TimelineEventSaveRequest> tlCaptor = ArgumentCaptor.forClass(TimelineEventSaveRequest.class);
        verify(timelineService).create(eq(88L), tlCaptor.capture());
        assertEquals(101L, tlCaptor.getValue().getChapterId());
        assertEquals(List.of(501L), tlCaptor.getValue().getLoreIds());
    }

    /**
     * 验证 save_episode_shots 在分镜集已有镜头且未传 overwrite=true 时拒绝覆盖，并返回工具错误
     */
    @Test
    void saveEpisodeShotsBlocksSilentOverwrite() throws Exception {
        StoryboardShotVO existingShot = new StoryboardShotVO();
        existingShot.setId("301");
        existingShot.setVisualAction("原有镜头");
        StoryboardEpisodeVO ep = new StoryboardEpisodeVO();
        ep.setId("201");
        ep.setShots(List.of(existingShot));
        when(storyboardService.listEpisodes(7L)).thenReturn(List.of(ep));

        ResponseEntity<String> resp = transport.handle("""
                {"jsonrpc":"2.0","id":4,"method":"tools/call","params":{
                  "name":"save_episode",
                  "arguments":{
                    "workId":"7",
                    "episodeId":"201",
                    "shots":[{"visualAction":"新镜头"}]
                  }
                }}
                """);

        JsonNode result = mapper.readTree(resp.getBody()).at("/result");
        assertTrue(result.path("isError").asBoolean());
        assertTrue(result.at("/content/0/text").asString().contains("overwrite=true"));
        verify(storyboardService, never()).saveEpisodeShots(any(), any(), any());
    }

    /**
     * 验证 append_shot_take 单镜精准回写视频 Take 时自动设为选定入片并推进状态为 video_ready
     */
    @Test
    void appendShotTakeAppendsAndAdvancesStatus() throws Exception {
        StoryboardShotVO shot = new StoryboardShotVO();
        shot.setId("301");
        shot.setDurationSec(4);
        shot.setShotSize("closeup");
        shot.setCameraMove("push_in");
        shot.setCameraAngle("eye");
        shot.setContinuity("cut");
        shot.setBeatType("hook");
        shot.setTension(5);
        shot.setVisualAction("雨水滴落刀锋");
        shot.setVoiceMode("silent");
        shot.setStatus("draft");
        shot.setTakes(List.of());

        StoryboardEpisodeVO ep = new StoryboardEpisodeVO();
        ep.setId("201");
        ep.setShots(List.of(shot));
        when(storyboardService.listEpisodes(7L)).thenReturn(List.of(ep));

        StoryboardShotVO updatedShot = new StoryboardShotVO();
        updatedShot.setId("301");
        updatedShot.setStatus("video_ready");
        ShotTakeDTO savedTake = new ShotTakeDTO();
        savedTake.setKind("video");
        savedTake.setSelected(true);
        updatedShot.setTakes(List.of(savedTake));
        StoryboardEpisodeVO updatedEp = new StoryboardEpisodeVO();
        updatedEp.setId("201");
        updatedEp.setShots(List.of(updatedShot));
        when(storyboardService.saveEpisodeShots(eq(7L), eq(201L), any(StoryboardShotsSaveRequest.class)))
                .thenReturn(updatedEp);

        ResponseEntity<String> resp = transport.handle("""
                {"jsonrpc":"2.0","id":5,"method":"tools/call","params":{
                  "name":"save_shot_media",
                  "arguments":{
                    "workId":"7",
                    "episodeId":"201",
                    "shotId":"301",
                    "kind":"video",
                    "persistToStorage":false,
                    "imageUrl":"https://cdn.example.com/frame.png",
                    "videoUrl":"https://cdn.example.com/clip.mp4",
                    "model":"Kling 1.6"
                  }
                }}
                """);

        JsonNode result = mapper.readTree(resp.getBody()).at("/result");
        assertFalse(result.path("isError").asBoolean());
        ArgumentCaptor<StoryboardShotsSaveRequest> captor = ArgumentCaptor.forClass(StoryboardShotsSaveRequest.class);
        verify(storyboardService).saveEpisodeShots(eq(7L), eq(201L), captor.capture());
        StoryboardShotsSaveRequest.StoryboardShotItem saved = captor.getValue().getShots().getFirst();
        assertEquals("video_ready", saved.getStatus());
        assertEquals(1, saved.getTakes().size());
        assertTrue(saved.getTakes().getFirst().getSelected());
    }

    /**
     * 验证 upload_storyboard_media 上传 Base64 视频到对象存储并自动继承镜头现有首帧作封面
     */
    @Test
    void uploadStoryboardMediaUploadsVideoAndInheritsExistingPoster() throws Exception {
        com.nebula.scribe.dto.ShotTakeDTO existingFrame = new com.nebula.scribe.dto.ShotTakeDTO();
        existingFrame.setId("take-kf1");
        existingFrame.setKind("keyframe");
        existingFrame.setImageUrl("https://s3.orccode.com/public/scribe/1/7/storyboard/kf1.jpg");
        existingFrame.setSelected(true);

        StoryboardShotVO shot = new StoryboardShotVO();
        shot.setId("301");
        shot.setSortOrder(1000);
        shot.setDurationSec(5);
        shot.setShotSize("medium");
        shot.setCameraMove("push_in");
        shot.setCameraAngle("eye");
        shot.setContinuity("cut");
        shot.setBeatType("hook");
        shot.setTension(4);
        shot.setVoiceMode("lipsync");
        shot.setStatus("keyframe_ready");
        shot.setTakes(List.of(existingFrame));

        StoryboardEpisodeVO ep = new StoryboardEpisodeVO();
        ep.setId("201");
        ep.setWorkId(7L);
        ep.setEpisodeNo(1);
        ep.setTitle("第一集");
        ep.setShots(List.of(shot));

        ScribeMediaUploadVO uploadedVideo = new ScribeMediaUploadVO();
        uploadedVideo.setUrl("https://s3.orccode.com/public/scribe/1/7/video/s01.mp4");
        uploadedVideo.setMediaKind("video");
        uploadedVideo.setContentType("video/mp4");
        uploadedVideo.setStorage("minio");

        when(mediaStorageService.isObjectStorageEnabled()).thenReturn(true);
        when(mediaStorageService.uploadBase64(any(), any(), any(), eq("video"), any(), eq(7L), eq("video")))
                .thenReturn(uploadedVideo);
        when(storyboardService.listEpisodes(7L)).thenReturn(List.of(ep));
        when(storyboardService.saveEpisodeShots(eq(7L), eq(201L), any(StoryboardShotsSaveRequest.class)))
                .thenReturn(ep);

        ResponseEntity<String> resp = transport.handle("""
                {"jsonrpc":"2.0","id":7,"method":"tools/call","params":{
                  "name":"save_shot_media",
                  "arguments":{
                    "workId":"7",
                    "episodeId":"201",
                    "shotId":"301",
                    "videoBase64":"AAAAGGZ0eXBpc29tAAACAGlzb21tcDQx",
                    "fileName":"s01.mp4",
                    "model":"Kling 2.1"
                  }
                }}
                """);

        JsonNode result = mapper.readTree(resp.getBody()).at("/result");
        assertFalse(result.path("isError").asBoolean());
        ArgumentCaptor<StoryboardShotsSaveRequest> captor = ArgumentCaptor.forClass(StoryboardShotsSaveRequest.class);
        verify(storyboardService).saveEpisodeShots(eq(7L), eq(201L), captor.capture());
        StoryboardShotsSaveRequest.StoryboardShotItem saved = captor.getValue().getShots().getFirst();
        assertEquals("video_ready", saved.getStatus());
        assertEquals(2, saved.getTakes().size());
        com.nebula.scribe.dto.ShotTakeDTO appended = saved.getTakes().get(1);
        assertEquals("https://s3.orccode.com/public/scribe/1/7/video/s01.mp4", appended.getVideoUrl());
        assertEquals("https://s3.orccode.com/public/scribe/1/7/storyboard/kf1.jpg", appended.getImageUrl());
        assertTrue(appended.getSelected());
    }

    /**
     * 验证 ScribeMcpToolProvider SPI 可扩展性与 ScribeMcpAccessGuard 权限守卫接口解耦
     */
    @Test
    void customProviderAndAccessGuardWorkPluggably() throws Exception {
        ScribeMcpAccessGuard denyingGuard = new ScribeMcpAccessGuard() {
            @Override
            public boolean isScopeEnforced() {
                return true;
            }

            @Override
            public boolean isGranted(String toolName, String scope) {
                return false;
            }
        };
        ScribeMcpToolProvider customProvider = new ScribeMcpToolProvider() {
            @Override
            public String groupId() {
                return "custom_ext";
            }

            @Override
            public String groupName() {
                return "自定义扩展";
            }

            @Override
            public String groupDescription() {
                return "测试扩展提供者";
            }

            @Override
            public int order() {
                return 99;
            }

            @Override
            public List<ScribeMcpToolSpec> provide(ScribeMcpToolContext context) {
                return List.of(new ScribeMcpToolSpec(
                        "ping_ext",
                        "扩展探测",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "测试自定义扩展注册",
                        null,
                        ScribeMcpInputSchema.object().build(),
                        args -> Map.of("ok", true)));
            }
        };

        ScribeMcpToolContext ctx = new ScribeMcpToolContext(mapper, validator, denyingGuard);
        ScribeMcpToolRegistry extRegistry = new ScribeMcpToolRegistry(List.of(customProvider), ctx, denyingGuard);
        ScribeMcpConfig cfg = new ScribeMcpConfig();
        ScribeMcpTransport extTransport = cfg.scribeMcpTransport();
        McpStatelessSyncServer extServer = cfg.scribeMcpServer(extTransport, extRegistry);
        try {
            ResponseEntity<String> resp = extTransport.handle("""
                    {"jsonrpc":"2.0","id":6,"method":"tools/call","params":{"name":"ping_ext","arguments":{}}}
                    """);
            JsonNode result = mapper.readTree(resp.getBody()).at("/result");
            assertTrue(result.path("isError").asBoolean());
            assertTrue(result.at("/content/0/text").asString().contains("scribe:read"));
            assertNotNull(extRegistry.buildCatalog("nebula-scribe", "1.0.0", "/scribe/mcp", ""));
        } finally {
            extServer.close();
        }
    }

    /**
     * 验证 select_shot_take 与 set_casting_primary_image 两个 MCP 切换主图工具
     */
    @Test
    void selectShotTakeAndSetCastingPrimaryImageSwitchMainImage() throws Exception {
        ShotTakeDTO take1 = new ShotTakeDTO();
        take1.setId("take-1");
        take1.setLabel("Take 01");
        take1.setImageUrl("https://cdn.example.com/s01_t1.jpg");
        take1.setSelected(true);

        ShotTakeDTO take2 = new ShotTakeDTO();
        take2.setId("take-2");
        take2.setLabel("Take 02");
        take2.setImageUrl("https://cdn.example.com/s01_t2.jpg");
        take2.setSelected(false);

        StoryboardShotVO shot = new StoryboardShotVO();
        shot.setId("501");
        shot.setVisualAction("雨夜镜头");
        shot.setStatus("keyframe_ready");
        shot.setTakes(List.of(take1, take2));

        StoryboardEpisodeVO ep = new StoryboardEpisodeVO();
        ep.setId("10");
        ep.setTitle("第1集");
        ep.setShots(List.of(shot));

        when(storyboardService.listEpisodes(6L)).thenReturn(List.of(ep));
        when(storyboardService.saveEpisodeShots(eq(6L), eq(10L), any(StoryboardShotsSaveRequest.class)))
                .thenAnswer(inv -> {
                    StoryboardShotsSaveRequest saved = inv.getArgument(2);
                    StoryboardShotVO outShot = new StoryboardShotVO();
                    outShot.setId("501");
                    outShot.setStatus(saved.getShots().getFirst().getStatus());
                    outShot.setTakes(saved.getShots().getFirst().getTakes());
                    StoryboardEpisodeVO outEp = new StoryboardEpisodeVO();
                    outEp.setId("10");
                    outEp.setShots(List.of(outShot));
                    return outEp;
                });

        ResponseEntity<String> takeResp = transport.handle("""
                {"jsonrpc":"2.0","id":20,"method":"tools/call","params":{
                  "name":"save_shot_media",
                  "arguments":{"workId":"6","episodeId":"10","shotId":"501","action":"select_take","takeIndex":2,"nextStatus":"approved"}
                }}
                """);
        JsonNode takeResult = mapper.readTree(takeResp.getBody()).at("/result");
        assertFalse(takeResult.path("isError").asBoolean());
        JsonNode shotBody = mapper.readTree(takeResult.at("/content/0/text").asString());
        assertEquals("approved", shotBody.path("status").asString());
        assertFalse(shotBody.at("/takes/0/selected").asBoolean());
        assertTrue(shotBody.at("/takes/1/selected").asBoolean());

        CastingImageVO img1 = new CastingImageVO();
        img1.setId("801");
        img1.setRole("front");
        img1.setIsPrimary(true);
        CastingImageVO img2 = new CastingImageVO();
        img2.setId("802");
        img2.setRole("full_body");
        img2.setIsPrimary(false);

        CastingGroupVO group = new CastingGroupVO();
        group.setId("70");
        group.setName("常服定妆");
        group.setImages(List.of(img1, img2));
        when(castingService.listGroups(6L, null)).thenReturn(List.of(group));
        when(castingService.updateImage(eq(6L), eq(70L), eq(802L), any(CastingImageUpdateRequest.class)))
                .thenReturn(group);

        ResponseEntity<String> primaryResp = transport.handle("""
                {"jsonrpc":"2.0","id":21,"method":"tools/call","params":{
                  "name":"save_casting",
                  "arguments":{"workId":"6","action":"set_primary_image","groupId":"70","imageIndex":2,"label":"全身定妆主图"}
                }}
                """);
        JsonNode primaryResult = mapper.readTree(primaryResp.getBody()).at("/result");
        assertFalse(primaryResult.path("isError").asBoolean());
        ArgumentCaptor<CastingImageUpdateRequest> cap = ArgumentCaptor.forClass(CastingImageUpdateRequest.class);
        verify(castingService).updateImage(eq(6L), eq(70L), eq(802L), cap.capture());
        assertTrue(Boolean.TRUE.equals(cap.getValue().getIsPrimary()));
        assertEquals("全身定妆主图", cap.getValue().getLabel());
    }
}
