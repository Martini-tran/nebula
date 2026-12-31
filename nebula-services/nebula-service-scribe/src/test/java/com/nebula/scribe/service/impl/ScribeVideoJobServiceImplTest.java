package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.nebula.common.core.context.UserContext;
import com.nebula.scribe.dto.ImageGenerateRequest;
import com.nebula.scribe.dto.ShotCharacterBindingDTO;
import com.nebula.scribe.dto.ShotEndFrameGenerateRequest;
import com.nebula.scribe.dto.ShotTakeDTO;
import com.nebula.scribe.dto.ShotVideoConfigDTO;
import com.nebula.scribe.dto.VideoJobSubmitRequest;
import com.nebula.scribe.entity.ScribeVideoJob;
import com.nebula.scribe.mapper.ScribeVideoJobMapper;
import com.nebula.scribe.mcp.service.ScribeMcpPlotService;
import com.nebula.scribe.media.ScribeMediaStorageService;
import com.nebula.scribe.service.ScribeCastingService;
import com.nebula.scribe.service.ScribeImageService;
import com.nebula.scribe.service.ScribeStoryboardService;
import com.nebula.scribe.video.ComfyUiVideoProvider;
import com.nebula.scribe.video.ComfyUiWorkflowTemplateRegistry;
import com.nebula.scribe.video.VideoCapability;
import com.nebula.scribe.video.VideoGenerationProvider;
import com.nebula.scribe.video.VideoPollResult;
import com.nebula.scribe.video.WorkflowExportVideoProvider;
import com.nebula.scribe.vo.CastingGroupVO;
import com.nebula.scribe.vo.CastingImageVO;
import com.nebula.scribe.vo.ImageGenerateResultVO;
import com.nebula.scribe.vo.ScribeMediaUploadVO;
import com.nebula.scribe.vo.StoryboardEpisodeVO;
import com.nebula.scribe.vo.StoryboardShotVO;
import com.nebula.scribe.vo.VideoJobVO;
import com.nebula.scribe.vo.WorkStyleBibleVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 统一视频生成与一致尾帧 / 3D Depth AI 重绘编排服务单元测试
 * 1. 验证 ComfyUI 三套标准 Workflow JSON 模板的特殊字符安全转义与编译合法性
 * 2. 验证 M2 单步一致尾帧 I2I 闭环、M4 资产与定妆正脸聚合、脱敏快照、轮询归档回写及手工成片上传
 *
 * @date: 2026-12-31 20:10:00
 * @author xiangqian
 */
class ScribeVideoJobServiceImplTest {

    /**
     * JSON 解析器
     */
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * 模拟视频任务 Mapper
     */
    private ScribeVideoJobMapper videoJobMapper;

    /**
     * 模拟分镜台服务
     */
    private ScribeStoryboardService storyboardService;

    /**
     * 模拟视觉定妆服务
     */
    private ScribeCastingService castingService;

    /**
     * 模拟站内生图服务
     */
    private ScribeImageService imageService;

    /**
     * 模拟媒体存储服务
     */
    private ScribeMediaStorageService mediaStorageService;

    /**
     * 模拟分镜 Take 回写服务
     */
    private ScribeMcpPlotService plotService;

    /**
     * 真实模板注册中心
     */
    private ComfyUiWorkflowTemplateRegistry templateRegistry;

    /**
     * 模拟在线 ComfyUI 提供商
     */
    private VideoGenerationProvider mockComfyProvider;

    /**
     * 被测服务实例
     */
    private ScribeVideoJobServiceImpl service;

    /**
     * 初始化 MyBatis-Plus 实体表元数据（供 LambdaUpdateWrapper 解析字段）
     */
    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ScribeVideoJob.class);
    }

    /**
     * 初始化测试上下文与依赖替身
     */
    @BeforeEach
    void setUp() {
        UserContext.set(42L, "author", Collections.emptyList(), Collections.emptyList());
        videoJobMapper = mock(ScribeVideoJobMapper.class);
        storyboardService = mock(ScribeStoryboardService.class);
        castingService = mock(ScribeCastingService.class);
        imageService = mock(ScribeImageService.class);
        mediaStorageService = mock(ScribeMediaStorageService.class);
        plotService = mock(ScribeMcpPlotService.class);
        templateRegistry = new ComfyUiWorkflowTemplateRegistry();

        mockComfyProvider = mock(VideoGenerationProvider.class);
        when(mockComfyProvider.providerCode()).thenReturn(ComfyUiVideoProvider.CODE);
        when(mockComfyProvider.displayName()).thenReturn("Mock ComfyUI");
        when(mockComfyProvider.capabilities()).thenReturn(EnumSet.allOf(VideoCapability.class));
        when(mockComfyProvider.isAvailable(any())).thenAnswer(inv -> {
            String url = inv.getArgument(0);
            return url != null && !url.isBlank();
        });

        service = new ScribeVideoJobServiceImpl(
                videoJobMapper,
                null,
                storyboardService,
                castingService,
                imageService,
                mediaStorageService,
                plotService,
                templateRegistry,
                List.of(mockComfyProvider, new WorkflowExportVideoProvider())
        );
    }

    /**
     * 清理线程上下文避免污染其他用例
     */
    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    /**
     * 验证三套标准化 ComfyUI 模板在包含双引号与换行符提示词时均可编译为合法 JSON
     */
    @Test
    void compileAllThreeWorkflowTemplatesWithSpecialCharacters() throws Exception {
        Map<String, String> strVars = Map.of(
                "JOB_ID", "901",
                "POSITIVE_PROMPT", "Cinematic \"rainy night\"\nsteady camera push-in",
                "VIDEO_PROMPT", "Vehicle \"slowly\" glides along rail\nno drift",
                "NEGATIVE_PROMPT", "blurry, \"text\", watermark",
                "START_FRAME_IMAGE", "https://oss.example.com/start.png",
                "END_FRAME_IMAGE", "https://oss.example.com/end.png",
                "DEPTH_VIDEO_FILE", "https://oss.example.com/depth.mp4",
                "DEPTH_FRAME0_IMAGE", "https://oss.example.com/frame0_depth.png",
                "CASTING_FACE_IMAGE", "https://oss.example.com/hero_front.png"
        );
        Map<String, Number> numVars = Map.of(
                "WIDTH", 480,
                "HEIGHT", 832,
                "FPS", 16,
                "NUM_FRAMES", 81,
                "STEPS", 24,
                "CFG", 6.0,
                "MOTION_STRENGTH", 0.35,
                "IMAGE_FIDELITY", 0.85,
                "SEED", 12345678L
        );

        for (String code : Set.of(
                ComfyUiWorkflowTemplateRegistry.WF_DEPTH_KEYFRAME,
                ComfyUiWorkflowTemplateRegistry.WF_I2V_FIRST_LAST,
                ComfyUiWorkflowTemplateRegistry.WF_V2V_DEPTH_REF)) {
            String compiled = templateRegistry.compile(code, strVars, numVars);
            JsonNode tree = JSON.readTree(compiled);
            assertTrue(tree.isObject());
            assertFalse(compiled.contains("{{"));
        }
    }

    /**
     * 验证 M2 单步一致尾帧闭环：自动附带首帧 + 角色定妆正脸调起 I2I 并归档 MinIO 写入 end_frame 槽位
     */
    @Test
    void generateShotEndFramePassesKeyframeAndCastingFaceToI2iAndAppendsEndFrameTake() {
        StoryboardEpisodeVO episode = sampleEpisodeWithFullSlots();
        when(storyboardService.getEpisode(10L, 20L)).thenReturn(episode);
        when(castingService.listGroups(10L, null)).thenReturn(sampleCastingGroups());
        when(castingService.getStyleBible(10L)).thenReturn(sampleStyleBible());

        ImageGenerateResultVO genRes = new ImageGenerateResultVO();
        genRes.setUrl("data:image/png;base64,iVBORw0KGgo=");
        genRes.setMimeType("image/png");
        genRes.setMode("i2i");
        genRes.setProvider("rova");
        genRes.setModel("nano-banana");
        when(imageService.generate(any(ImageGenerateRequest.class))).thenReturn(genRes);

        when(mediaStorageService.isObjectStorageEnabled()).thenReturn(true);
        ScribeMediaUploadVO uploaded = new ScribeMediaUploadVO();
        uploaded.setUrl("https://minio.example.com/scribe/shot_30_end_frame.png");
        uploaded.setMediaKind("image");
        when(mediaStorageService.uploadBase64(any(), any(), any(), eq("image"), eq(42L), eq(10L), eq("storyboard")))
                .thenReturn(uploaded);

        StoryboardShotVO returnedShot = episode.getShots().getFirst();
        when(plotService.appendShotTake(eq(10L), eq(20L), eq(30L), any(ShotTakeDTO.class), eq(true), isNull()))
                .thenReturn(returnedShot);

        ShotEndFrameGenerateRequest req = new ShotEndFrameGenerateRequest();
        req.setDeltaPrompt("保持轨道与光影不变，主角缓慢向前迈出半步");

        Map<String, Object> result = service.generateShotEndFrame(10L, 20L, 30L, req);

        ArgumentCaptor<ImageGenerateRequest> imgCaptor = ArgumentCaptor.forClass(ImageGenerateRequest.class);
        verify(imageService).generate(imgCaptor.capture());
        assertEquals(
                List.of(
                        "https://minio.example.com/shot30/start.png",
                        "https://minio.example.com/casting/hero_front.png"),
                imgCaptor.getValue().getReferenceImages());
        assertEquals("9:16", imgCaptor.getValue().getAspectRatio());

        ArgumentCaptor<ShotTakeDTO> takeCaptor = ArgumentCaptor.forClass(ShotTakeDTO.class);
        verify(plotService).appendShotTake(eq(10L), eq(20L), eq(30L), takeCaptor.capture(), eq(true), isNull());
        assertEquals("end_frame", takeCaptor.getValue().getKind());
        assertEquals("https://minio.example.com/scribe/shot_30_end_frame.png", takeCaptor.getValue().getImageUrl());
        assertEquals(1, result.get("castingRefCount"));
        assertEquals("https://minio.example.com/scribe/shot_30_end_frame.png", result.get("imageUrl"));
    }

    /**
     * 验证 M4 提交任务自动聚合深度视频与定妆正脸、对齐 4k+1 帧数且绝不将密钥写入数据库快照
     */
    @Test
    void submitJobWithDepthRefWorkflowAggregatesAssetsAlignsFramesAndScrubsApiKey() throws Exception {
        StoryboardEpisodeVO episode = sampleEpisodeWithFullSlots();
        when(storyboardService.getEpisode(10L, 20L)).thenReturn(episode);
        when(castingService.listGroups(10L, null)).thenReturn(sampleCastingGroups());
        when(castingService.getStyleBible(10L)).thenReturn(sampleStyleBible());

        AtomicReference<ScribeVideoJob> stored = new AtomicReference<>();
        doAnswer(inv -> {
            ScribeVideoJob entity = inv.getArgument(0);
            entity.setId(777L);
            entity.setCreateTime(LocalDateTime.now());
            stored.set(entity);
            return 1;
        }).when(videoJobMapper).insert(any(ScribeVideoJob.class));

        doAnswer(inv -> {
            ScribeVideoJob current = stored.get();
            current.setExternalTaskId("export-777");
            current.setStatus("PENDING");
            current.setProgress(10);
            return 1;
        }).when(videoJobMapper).update(any(ScribeVideoJob.class), any(LambdaUpdateWrapper.class));
        when(videoJobMapper.selectById(777L)).thenAnswer(inv -> stored.get());

        VideoJobSubmitRequest req = new VideoJobSubmitRequest();
        req.setWorkId(10L);
        req.setEpisodeId(20L);
        req.setShotId(30L);
        req.setWorkflowCode(ComfyUiWorkflowTemplateRegistry.WF_V2V_DEPTH_REF);
        req.setProviderCode(WorkflowExportVideoProvider.CODE);
        req.setFps(16);
        req.setDurationSec(5);
        req.setProviderApiKey("sk-super-secret-must-not-persist");

        VideoJobVO vo = service.submitJob(req);

        assertEquals("777", vo.getId());
        assertEquals(ComfyUiWorkflowTemplateRegistry.WF_V2V_DEPTH_REF, vo.getWorkflowCode());
        assertEquals(81, vo.getRequestSnapshot().get("numFrames"));
        assertEquals("https://minio.example.com/shot30/depth.mp4", vo.getRequestSnapshot().get("depthVideoUrl"));
        assertEquals("https://minio.example.com/shot30/start.png", vo.getRequestSnapshot().get("startFrameUrl"));
        assertEquals(
                List.of("https://minio.example.com/casting/hero_front.png"),
                vo.getRequestSnapshot().get("castingFaceUrls"));
        assertFalse(stored.get().getRequestSnapshotJson().contains("sk-super-secret-must-not-persist"));
        assertEquals(81, ScribeVideoJobServiceImpl.alignWanFrameCount(16, 5));
        assertEquals(49, ScribeVideoJobServiceImpl.alignWanFrameCount(16, 3));
    }

    /**
     * 验证轮询 ComfyUI 完成后自动将临时直链永久归档 MinIO 并回写目标分镜 video 槽位
     */
    @Test
    void pollJobPersistsCompletedOutputToMinioAndWritesBackShotTake() {
        ScribeVideoJob job = new ScribeVideoJob();
        job.setId(888L);
        job.setUserId(42L);
        job.setWorkId(10L);
        job.setEpisodeId(20L);
        job.setShotId(30L);
        job.setProviderCode(ComfyUiVideoProvider.CODE);
        job.setWorkflowCode(ComfyUiWorkflowTemplateRegistry.WF_V2V_DEPTH_REF);
        job.setExternalTaskId("prompt-abc-123");
        job.setStatus("SUBMITTED");
        job.setProgress(20);
        job.setRequestSnapshotJson("{\"providerBaseUrl\":\"http://127.0.0.1:8188\",\"startFrameUrl\":\"https://minio.example.com/shot30/start.png\",\"seed\":999}");
        job.setCreateTime(LocalDateTime.now().minusSeconds(12));

        when(videoJobMapper.selectById(888L)).thenReturn(job);
        when(mockComfyProvider.poll("prompt-abc-123", "http://127.0.0.1:8188", null))
                .thenReturn(new VideoPollResult(
                        "SUCCEEDED", 95, "http://127.0.0.1:8188/view?filename=out.mp4", "video", null));

        when(mediaStorageService.isObjectStorageEnabled()).thenReturn(true);
        ScribeMediaUploadVO archived = new ScribeMediaUploadVO();
        archived.setUrl("https://minio.example.com/scribe/studio3d/out.mp4");
        archived.setMediaKind("video");
        when(mediaStorageService.persistRemoteUrl(
                "http://127.0.0.1:8188/view?filename=out.mp4", "video", 42L, 10L, "studio3d"))
                .thenReturn(archived);

        when(plotService.appendShotTake(eq(10L), eq(20L), eq(30L), any(ShotTakeDTO.class), eq(true), isNull()))
                .thenReturn(new StoryboardShotVO());

        service.pollJob(888L, null, null);

        ArgumentCaptor<ShotTakeDTO> takeCaptor = ArgumentCaptor.forClass(ShotTakeDTO.class);
        verify(plotService).appendShotTake(eq(10L), eq(20L), eq(30L), takeCaptor.capture(), eq(true), isNull());
        assertEquals("video", takeCaptor.getValue().getKind());
        assertEquals("https://minio.example.com/scribe/studio3d/out.mp4", takeCaptor.getValue().getVideoUrl());
        assertEquals("https://minio.example.com/shot30/start.png", takeCaptor.getValue().getImageUrl());
    }

    /**
     * 验证离线 Workflow 导出模式下手工回传成片 MP4 可自动归档 MinIO 并写入分镜
     */
    @Test
    void completeJobWithUploadArchivesMp4AndAppendsVideoTake() {
        ScribeVideoJob job = new ScribeVideoJob();
        job.setId(999L);
        job.setUserId(42L);
        job.setWorkId(10L);
        job.setEpisodeId(20L);
        job.setShotId(30L);
        job.setProviderCode(WorkflowExportVideoProvider.CODE);
        job.setWorkflowCode(ComfyUiWorkflowTemplateRegistry.WF_I2V_FIRST_LAST);
        job.setStatus("PENDING");
        job.setProgress(10);
        job.setRequestSnapshotJson("{\"startFrameUrl\":\"https://minio.example.com/shot30/start.png\"}");
        job.setCreateTime(LocalDateTime.now().minusSeconds(30));

        when(videoJobMapper.selectById(999L)).thenReturn(job);

        MultipartFile file = mock(MultipartFile.class);
        when(file.isEmpty()).thenReturn(false);

        ScribeMediaUploadVO uploaded = new ScribeMediaUploadVO();
        uploaded.setUrl("https://minio.example.com/scribe/studio3d/manual_done.mp4");
        uploaded.setMediaKind("video");
        uploaded.setSizeBytes(4_096_000L);
        when(mediaStorageService.uploadMultipart(file, 42L, 10L, "studio3d")).thenReturn(uploaded);
        when(plotService.appendShotTake(eq(10L), eq(20L), eq(30L), any(ShotTakeDTO.class), eq(true), isNull()))
                .thenReturn(new StoryboardShotVO());

        service.completeJobWithUpload(999L, file, "RunningHub 跑片完成");

        ArgumentCaptor<ShotTakeDTO> takeCaptor = ArgumentCaptor.forClass(ShotTakeDTO.class);
        verify(plotService).appendShotTake(eq(10L), eq(20L), eq(30L), takeCaptor.capture(), eq(true), isNull());
        assertEquals("video", takeCaptor.getValue().getKind());
        assertEquals("https://minio.example.com/scribe/studio3d/manual_done.mp4", takeCaptor.getValue().getVideoUrl());
        assertEquals("RunningHub 跑片完成", takeCaptor.getValue().getNote());
    }

    /**
     * 构造包含首帧、尾帧、深度视频与角色绑定的示例分镜集
     *
     * @return 分镜集视图
     */
    private static StoryboardEpisodeVO sampleEpisodeWithFullSlots() {
        ShotTakeDTO keyframe = new ShotTakeDTO();
        keyframe.setId("tk_kf");
        keyframe.setKind("keyframe");
        keyframe.setImageUrl("https://minio.example.com/shot30/start.png");
        keyframe.setSelected(true);

        ShotTakeDTO depthVideo = new ShotTakeDTO();
        depthVideo.setId("tk_dv");
        depthVideo.setKind("depth_video");
        depthVideo.setVideoUrl("https://minio.example.com/shot30/depth.mp4");
        depthVideo.setSelected(true);

        ShotCharacterBindingDTO binding = new ShotCharacterBindingDTO();
        binding.setCharacterId(501L);
        binding.setGroupId("grp_1");

        ShotVideoConfigDTO cfg = new ShotVideoConfigDTO();
        cfg.setMode("v2v_depth_control");
        cfg.setMotionStrength(0.32);
        cfg.setImageFidelity(0.88);
        cfg.setStabilityAnchor("car wheels stay on top of the track");
        cfg.setAttachCastingRefs(true);

        StoryboardShotVO shot = new StoryboardShotVO();
        shot.setId("30");
        shot.setDurationSec(5);
        shot.setImagePrompt("Rainy mountain railway, neon reflections");
        shot.setVideoPrompt("Slow tracking shot along the rail");
        shot.setCharacterBindings(List.of(binding));
        shot.setVideoConfig(cfg);
        shot.setTakes(List.of(keyframe, depthVideo));

        StoryboardEpisodeVO ep = new StoryboardEpisodeVO();
        ep.setId("20");
        ep.setWorkId(10L);
        ep.setAspectRatio("9:16");
        ep.setShots(List.of(shot));
        return ep;
    }

    /**
     * 构造包含正脸与侧脸的示例角色定妆组列表
     *
     * @return 定妆组列表
     */
    private static List<CastingGroupVO> sampleCastingGroups() {
        CastingImageVO side = new CastingImageVO();
        side.setRole("side");
        side.setUrl("https://minio.example.com/casting/hero_side.png");
        side.setIsPrimary(false);

        CastingImageVO front = new CastingImageVO();
        front.setRole("front_closeup");
        front.setUrl("https://minio.example.com/casting/hero_front.png");
        front.setIsPrimary(true);

        CastingGroupVO group = new CastingGroupVO();
        group.setId("grp_1");
        group.setCharacterId(501L);
        group.setIsDefault(true);
        group.setImages(List.of(side, front));
        return List.of(group);
    }

    /**
     * 构造示例画风圣经
     *
     * @return 画风圣经视图
     */
    private static WorkStyleBibleVO sampleStyleBible() {
        WorkStyleBibleVO bible = new WorkStyleBibleVO();
        bible.setWorkId(10L);
        bible.setNegativePrompt("cartoonish, lowres");
        return bible;
    }
}
