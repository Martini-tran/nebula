package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.common.oss.api.ObjectStorageService;
import com.nebula.scribe.dto.ShotTakeDTO;
import com.nebula.scribe.dto.Studio3dProjectSaveRequest;
import com.nebula.scribe.dto.Studio3dPushToStoryboardRequest;
import com.nebula.scribe.dto.Studio3dRenderCreateRequest;
import com.nebula.scribe.dto.Studio3dShotSaveRequest;
import com.nebula.scribe.entity.ScribeStudio3dProject;
import com.nebula.scribe.entity.ScribeStudio3dRenderJob;
import com.nebula.scribe.entity.ScribeStudio3dShot;
import com.nebula.scribe.entity.ScribeWork;
import com.nebula.scribe.mapper.ScribeStudio3dProjectMapper;
import com.nebula.scribe.mapper.ScribeStudio3dRenderJobMapper;
import com.nebula.scribe.mapper.ScribeStudio3dShotMapper;
import com.nebula.scribe.mapper.ScribeWorkMapper;
import com.nebula.scribe.mcp.service.ScribeMcpPlotService;
import com.nebula.scribe.media.ScribeMediaStorageService;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.vo.ScribeMediaUploadVO;
import com.nebula.scribe.vo.StoryboardShotVO;
import com.nebula.scribe.vo.Studio3dProjectVO;
import com.nebula.scribe.vo.Studio3dRenderJobVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.multipart.MultipartFile;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 3D 制片工坊服务单元测试
 * 1. 验证 3D 场景工程创建、镜头编排与渲染任务双路线产物槽位初始化
 * 2. 验证 MinIO 渲染产物上传校验、任务完成联动与一键回写分镜抽卡池（含 Depth 槽位映射）
 *
 * @date: 2026-12-31 18:24:00
 * @author xiangqian
 */
class ScribeStudio3dServiceImplTest {

    /**
     * 模拟 3D 场景工程 Mapper
     */
    private ScribeStudio3dProjectMapper projectMapper;

    /**
     * 模拟 3D 镜头 Mapper
     */
    private ScribeStudio3dShotMapper shotMapper;

    /**
     * 模拟 3D 渲染任务 Mapper
     */
    private ScribeStudio3dRenderJobMapper renderJobMapper;

    /**
     * 模拟作品 Mapper
     */
    private ScribeWorkMapper workMapper;

    /**
     * 模拟媒体存储服务
     */
    private ScribeMediaStorageService mediaStorageService;

    /**
     * 模拟对象存储提供器
     */
    private ObjectProvider<ObjectStorageService> objectStorageProvider;

    /**
     * 模拟分镜回写服务
     */
    private ScribeMcpPlotService plotService;

    /**
     * 被测 3D 制片工坊服务
     */
    private ScribeStudio3dServiceImpl service;

    /**
     * 初始化 MyBatis-Plus 实体元数据
     */
    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ScribeWork.class);
        TableInfoHelper.initTableInfo(assistant, ScribeStudio3dProject.class);
        TableInfoHelper.initTableInfo(assistant, ScribeStudio3dShot.class);
        TableInfoHelper.initTableInfo(assistant, ScribeStudio3dRenderJob.class);
    }

    /**
     * 每个用例前装配登录作者与桩对象
     */
    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        projectMapper = mock(ScribeStudio3dProjectMapper.class);
        shotMapper = mock(ScribeStudio3dShotMapper.class);
        renderJobMapper = mock(ScribeStudio3dRenderJobMapper.class);
        workMapper = mock(ScribeWorkMapper.class);
        mediaStorageService = mock(ScribeMediaStorageService.class);
        objectStorageProvider = mock(ObjectProvider.class);
        plotService = mock(ScribeMcpPlotService.class);

        service = new ScribeStudio3dServiceImpl(
                projectMapper,
                shotMapper,
                renderJobMapper,
                new ScribeWorkGuard(workMapper),
                mediaStorageService,
                objectStorageProvider,
                plotService,
                "public");

        UserContext.set(42L, "author", Collections.emptyList(), Collections.emptyList());
        ScribeWork work = new ScribeWork();
        work.setId(7L);
        work.setUserId(42L);
        work.setTitle("雾都纪事");
        when(workMapper.selectOne(any(Wrapper.class))).thenReturn(work);
    }

    /**
     * 清理作者上下文
     */
    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    /**
     * 验证创建 3D 场景工程及新建 Depth 预演渲染任务时自动初始化三件套产物槽位
     */
    @Test
    void createProjectAndDepthRenderJobInitializesThreeOutputSlots() {
        final ScribeStudio3dProject[] savedProject = new ScribeStudio3dProject[1];
        doAnswer(inv -> {
            ScribeStudio3dProject p = inv.getArgument(0);
            p.setId(101L);
            savedProject[0] = p;
            return 1;
        }).when(projectMapper).insert(any(ScribeStudio3dProject.class));
        when(projectMapper.selectById(101L)).thenAnswer(inv -> savedProject[0]);
        when(projectMapper.selectBatchIds(any())).thenAnswer(inv -> List.of(savedProject[0]));
        when(shotMapper.selectList(any(Wrapper.class))).thenReturn(List.of());

        Studio3dProjectSaveRequest projReq = new Studio3dProjectSaveRequest();
        projReq.setName("高架轨道追车预演");
        projReq.setWorkId(7L);
        projReq.setPipelineMode("depth_ai_restyle");
        projReq.setAspectRatio("9:16");
        projReq.setFps(16);

        Studio3dProjectVO projVo = service.createProject(projReq);
        assertEquals("101", projVo.getId());
        assertEquals("雾都纪事", projVo.getWorkTitle());
        assertEquals("workbench_depth", projVo.getRenderEngine());

        ScribeStudio3dShot shot = new ScribeStudio3dShot();
        shot.setId(201L);
        shot.setProjectId(101L);
        shot.setUserId(42L);
        shot.setShotNo("S01");
        shot.setTitle("高架弯道入镜");
        shot.setStartFrame(1);
        shot.setEndFrame(80);
        when(shotMapper.selectById(201L)).thenReturn(shot);
        when(shotMapper.selectBatchIds(any())).thenReturn(List.of(shot));

        doAnswer(inv -> {
            inv.<ScribeStudio3dRenderJob>getArgument(0).setId(301L);
            return 1;
        }).when(renderJobMapper).insert(any(ScribeStudio3dRenderJob.class));

        Studio3dRenderCreateRequest renderReq = new Studio3dRenderCreateRequest();
        renderReq.setProjectId(101L);
        renderReq.setShotId(201L);
        Studio3dRenderJobVO jobVo = service.createRenderJob(renderReq);

        assertEquals("301", jobVo.getId());
        assertEquals("S01", jobVo.getShotNo());
        assertEquals(3, jobVo.getOutputs().size());
        assertEquals("previs_video", jobVo.getOutputs().get(0).getKind());
        assertEquals("depth_video", jobVo.getOutputs().get(1).getKind());
        assertEquals("depth_frame0", jobVo.getOutputs().get(2).getKind());
    }

    /**
     * 验证上传 3D 直出成片后自动标记任务完成，并可将产物一键回写到分镜镜头
     */
    @Test
    void uploadRenderOutputAndPushToStoryboardMapsSlotKindProperly() {
        ScribeStudio3dProject proj = new ScribeStudio3dProject();
        proj.setId(101L);
        proj.setUserId(42L);
        proj.setName("江南庭院 3D 直出");
        proj.setAspectRatio("16:9");

        ScribeStudio3dRenderJob job = new ScribeStudio3dRenderJob();
        job.setId(301L);
        job.setUserId(42L);
        job.setProjectId(101L);
        job.setProjectName("江南庭院 3D 直出");
        job.setShotId(201L);
        job.setShotLabel("S01 · 长廊缓推");
        job.setWorkId(7L);
        job.setWorkTitle("雾都纪事");
        job.setPipelineMode("blender_direct");
        job.setRenderEngine("eevee_next");
        job.setResolution("1920x1080");
        job.setFps(24);
        job.setSamples(64);
        job.setStatus("running");
        job.setProgress(50);
        job.setOutputs("[{\"label\":\"3D 直出成片\",\"kind\":\"final_video\",\"fileName\":\"S01_final.mp4\"}]");

        when(renderJobMapper.selectById(301L)).thenReturn(job);
        when(projectMapper.selectBatchIds(any())).thenReturn(List.of(proj));
        when(shotMapper.selectBatchIds(any())).thenReturn(List.of());

        ScribeMediaUploadVO uploadVo = new ScribeMediaUploadVO();
        uploadVo.setMediaKind("video");
        uploadVo.setUrl("https://s3.orccode.com/public/scribe/studio3d/42/7/s01_final.mp4");
        uploadVo.setFileName("S01_final.mp4");
        uploadVo.setSizeBytes(102400L);
        when(mediaStorageService.uploadMultipart(any(), eq(42L), eq(7L), eq("studio3d"))).thenReturn(uploadVo);

        doAnswer(inv -> {
            // 同步更新桩对象以模拟 DB 写入结果
            job.setStatus("succeeded");
            job.setProgress(100);
            job.setOutputs("[{\"label\":\"3D 直出成片\",\"kind\":\"final_video\",\"fileName\":\"S01_final.mp4\","
                    + "\"url\":\"https://s3.orccode.com/public/scribe/studio3d/42/7/s01_final.mp4\",\"fileSize\":102400}]");
            return 1;
        }).when(renderJobMapper).update(any(ScribeStudio3dRenderJob.class), any(Wrapper.class));

        MultipartFile mp4 = mockMultipart("S01_final.mp4", 102400L);
        Studio3dRenderJobVO uploadedJob = service.uploadRenderOutput(301L, "final_video", mp4, null, false);
        assertEquals("succeeded", uploadedJob.getStatus());
        assertEquals(100, uploadedJob.getProgress());

        StoryboardShotVO shotVo = new StoryboardShotVO();
        shotVo.setId("501");
        when(plotService.appendShotTake(eq(7L), eq(88L), eq(501L), any(ShotTakeDTO.class), eq(true), eq(null)))
                .thenReturn(shotVo);

        Studio3dPushToStoryboardRequest pushReq = new Studio3dPushToStoryboardRequest();
        pushReq.setWorkId(7L);
        pushReq.setEpisodeId(88L);
        pushReq.setShotId(501L);
        pushReq.setSelect(true);

        Map<String, Object> receipt = service.pushOutputsToStoryboard(301L, pushReq);
        assertEquals(1, receipt.get("pushedCount"));
        assertNotNull(receipt.get("shot"));

        ArgumentCaptor<ShotTakeDTO> takeCaptor = ArgumentCaptor.forClass(ShotTakeDTO.class);
        verify(plotService, times(1))
                .appendShotTake(eq(7L), eq(88L), eq(501L), takeCaptor.capture(), eq(true), eq(null));
        ShotTakeDTO pushedTake = takeCaptor.getValue();
        assertEquals("video", pushedTake.getKind());
        assertEquals("https://s3.orccode.com/public/scribe/studio3d/42/7/s01_final.mp4", pushedTake.getVideoUrl());
    }

    /**
     * 验证非法产物槽位上传图片到视频槽位时拒绝写入
     */
    @Test
    void uploadRenderOutputRejectsMismatchedMediaKind() {
        ScribeStudio3dRenderJob job = new ScribeStudio3dRenderJob();
        job.setId(301L);
        job.setUserId(42L);
        job.setProjectId(101L);
        job.setWorkId(7L);
        job.setStatus("queued");
        when(renderJobMapper.selectById(301L)).thenReturn(job);

        ScribeMediaUploadVO imgVo = new ScribeMediaUploadVO();
        imgVo.setMediaKind("image");
        imgVo.setUrl("https://s3.orccode.com/public/test.png");
        when(mediaStorageService.uploadMultipart(any(), eq(42L), eq(7L), eq("studio3d"))).thenReturn(imgVo);

        MultipartFile png = mockMultipart("bad.png", 128L);
        BizException ex = assertThrows(BizException.class,
                () -> service.uploadRenderOutput(301L, "depth_video", png, null, false));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getCode());
    }

    /**
     * 构造最小可用 MultipartFile 桩对象
     *
     * @param fileName 文件名
     * @param size     文件体积（字节）
     * @return MultipartFile 模拟实例
     */
    private static MultipartFile mockMultipart(String fileName, long size) {
        MultipartFile mf = mock(MultipartFile.class);
        when(mf.isEmpty()).thenReturn(false);
        when(mf.getOriginalFilename()).thenReturn(fileName);
        when(mf.getSize()).thenReturn(size);
        return mf;
    }

    /**
     * 验证镜头起止帧合法性校验与创建镜头自动补全镜号
     */
    @Test
    void addShotAutoGeneratesShotNoAndBoundsEndFrame() {
        ScribeStudio3dProject proj = new ScribeStudio3dProject();
        proj.setId(101L);
        proj.setUserId(42L);
        proj.setName("测试工程");
        proj.setFps(16);
        when(projectMapper.selectById(101L)).thenReturn(proj);
        when(shotMapper.selectList(any(Wrapper.class))).thenReturn(List.of());

        Studio3dShotSaveRequest req = new Studio3dShotSaveRequest();
        req.setTitle("首镜俯拍");
        req.setStartFrame(1);
        req.setEndFrame(80);
        service.addShot(101L, req);

        ArgumentCaptor<ScribeStudio3dShot> captor = ArgumentCaptor.forClass(ScribeStudio3dShot.class);
        verify(shotMapper).insert(captor.capture());
        assertEquals("S01", captor.getValue().getShotNo());
        assertEquals(1, captor.getValue().getStartFrame());
        assertEquals(80, captor.getValue().getEndFrame());
    }
}
