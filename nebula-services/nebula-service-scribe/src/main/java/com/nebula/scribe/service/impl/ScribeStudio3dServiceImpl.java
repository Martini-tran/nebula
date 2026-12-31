package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.common.oss.api.ObjectStorageService;
import com.nebula.scribe.dto.ShotTakeDTO;
import com.nebula.scribe.dto.Studio3dProjectSaveRequest;
import com.nebula.scribe.dto.Studio3dPushToStoryboardRequest;
import com.nebula.scribe.dto.Studio3dRenderCreateRequest;
import com.nebula.scribe.dto.Studio3dRenderStatusRequest;
import com.nebula.scribe.dto.Studio3dShotSaveRequest;
import com.nebula.scribe.entity.ScribeStudio3dProject;
import com.nebula.scribe.entity.ScribeStudio3dRenderJob;
import com.nebula.scribe.entity.ScribeStudio3dShot;
import com.nebula.scribe.entity.ScribeWork;
import com.nebula.scribe.mapper.ScribeStudio3dProjectMapper;
import com.nebula.scribe.mapper.ScribeStudio3dRenderJobMapper;
import com.nebula.scribe.mapper.ScribeStudio3dShotMapper;
import com.nebula.scribe.mcp.service.ScribeMcpPlotService;
import com.nebula.scribe.media.ScribeMediaStorageService;
import com.nebula.scribe.service.ScribeStudio3dService;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.vo.ScribeMediaUploadVO;
import com.nebula.scribe.vo.StoryboardShotVO;
import com.nebula.scribe.vo.Studio3dProjectVO;
import com.nebula.scribe.vo.Studio3dRenderJobVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 3D 制片工坊服务实现
 * 1. 维护作者隔离的 3D 场景工程、模型库资产绑定与镜头帧区间编排，支持 {@code .blend/.zip} 文件归档 MinIO
 * 2. 维护双路线（Blender 3D 直出 / Depth 预演+AI 重绘）渲染任务、MinIO 产物直传与一键回写分镜抽卡池（Takes）
 *
 * @date: 2026-12-31 18:22:00
 * @author xiangqian
 */
@Slf4j
@Service
public class ScribeStudio3dServiceImpl implements ScribeStudio3dService {

    /**
     * 单个 Blender 工程文件体积上限（200MB）
     */
    private static final long MAX_BLEND_FILE_BYTES = 200L * 1024 * 1024;

    /**
     * 镜头稀疏排序步长
     */
    private static final int SHOT_SORT_STEP = 100;

    /**
     * 合法 3D 出片路线集合
     */
    private static final Set<String> PIPELINE_MODES = Set.of("blender_direct", "depth_ai_restyle");

    /**
     * 合法 Blender 渲染引擎集合
     */
    private static final Set<String> RENDER_ENGINES = Set.of("eevee_next", "cycles", "workbench_depth");

    /**
     * 合法画幅比例集合
     */
    private static final Set<String> ASPECT_RATIOS = Set.of("9:16", "16:9", "1:1");

    /**
     * 合法 3D 工程状态集合
     */
    private static final Set<String> PROJECT_STATUSES = Set.of("blocking", "ready", "rendering", "done");

    /**
     * 合法 3D 镜头状态集合
     */
    private static final Set<String> SHOT_STATUSES = Set.of("draft", "exported", "rendered");

    /**
     * 合法 3D 渲染任务状态集合
     */
    private static final Set<String> RENDER_STATUSES = Set.of("queued", "running", "succeeded", "failed");

    /**
     * 合法 3D 渲染产物槽位类型集合
     */
    private static final Set<String> OUTPUT_KINDS = Set.of(
            "final_video", "previs_video", "depth_video", "depth_frame0");

    /**
     * 允许上传的 3D 工程文件扩展名集合
     */
    private static final Set<String> BLEND_EXTENSIONS = Set.of(".blend", ".zip");

    /**
     * 产物槽位默认中文标签映射
     */
    private static final Map<String, String> OUTPUT_KIND_LABELS = Map.of(
            "final_video", "3D 直出成片",
            "previs_video", "灰模预演视频",
            "depth_video", "Depth 深度视频",
            "depth_frame0", "首帧深度图");

    /**
     * Jackson JSON 序列化器
     */
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * 绑定模型资产数组反序列化类型
     */
    private static final TypeReference<List<Studio3dProjectVO.BoundAssetItem>> BOUND_ASSET_LIST =
            new TypeReference<>() {
            };

    /**
     * 渲染产物清单数组反序列化类型
     */
    private static final TypeReference<List<Studio3dRenderJobVO.OutputItem>> OUTPUT_ITEM_LIST =
            new TypeReference<>() {
            };

    /**
     * 3D 场景工程 Mapper
     */
    private final ScribeStudio3dProjectMapper projectMapper;

    /**
     * 3D 镜头编排 Mapper
     */
    private final ScribeStudio3dShotMapper shotMapper;

    /**
     * 3D 渲染任务 Mapper
     */
    private final ScribeStudio3dRenderJobMapper renderJobMapper;

    /**
     * 作品归属守卫（可为空，供单测按需装配）
     */
    private final ScribeWorkGuard workGuard;

    /**
     * 媒体存储服务（承载视频与图片产物直传 MinIO / 作者自定义存储）
     */
    private final ScribeMediaStorageService mediaStorageService;

    /**
     * 通用对象存储服务提供器（承载 .blend / .zip 二进制工程归档）
     */
    private final ObjectProvider<ObjectStorageService> objectStorageProvider;

    /**
     * 分镜单镜抽卡版本回写服务
     */
    private final ScribeMcpPlotService plotService;

    /**
     * 默认对象存储公开桶名称
     */
    private final String publicBucket;

    /**
     * 构造 3D 制片工坊服务（Spring 自动装配入口）
     *
     * @param projectMapper         3D 场景工程 Mapper
     * @param shotMapper            3D 镜头 Mapper
     * @param renderJobMapper       3D 渲染任务 Mapper
     * @param workGuard             作品归属守卫
     * @param mediaStorageService   媒体存储服务
     * @param objectStorageProvider 对象存储服务提供器
     * @param plotService           分镜 Take 回写服务
     * @param publicBucket          对象存储公开桶名称
     */
    @Autowired
    public ScribeStudio3dServiceImpl(
            ScribeStudio3dProjectMapper projectMapper,
            ScribeStudio3dShotMapper shotMapper,
            ScribeStudio3dRenderJobMapper renderJobMapper,
            @Autowired(required = false) ScribeWorkGuard workGuard,
            ScribeMediaStorageService mediaStorageService,
            ObjectProvider<ObjectStorageService> objectStorageProvider,
            ScribeMcpPlotService plotService,
            @Value("${nebula.scribe.media.public-bucket:public}") String publicBucket) {
        this.projectMapper = projectMapper;
        this.shotMapper = shotMapper;
        this.renderJobMapper = renderJobMapper;
        this.workGuard = workGuard;
        this.mediaStorageService = mediaStorageService;
        this.objectStorageProvider = objectStorageProvider;
        this.plotService = plotService;
        this.publicBucket = StringUtils.hasText(publicBucket) ? publicBucket.trim() : "public";
    }

    /**
     * 查询当前作者名下的 3D 场景工程列表（批量组装镜头列表避免 N+1）
     *
     * @param pipelineMode 可选出片路线筛选
     * @param workId       可选关联作品 ID 筛选
     * @param keyword      可选关键词搜索
     * @return 按更新时间倒序排列的 3D 场景工程列表
     */
    @Override
    public List<Studio3dProjectVO> listProjects(String pipelineMode, Long workId, String keyword) {
        Long userId = requireUserId();
        boolean admin = isAdmin(userId);
        String cleanMode = StringUtils.hasText(pipelineMode) ? pipelineMode.trim() : null;
        if (cleanMode != null && !"all".equalsIgnoreCase(cleanMode) && !PIPELINE_MODES.contains(cleanMode)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "不支持的 3D 出片路线：" + cleanMode);
        }

        LambdaQueryWrapper<ScribeStudio3dProject> wrapper = new LambdaQueryWrapper<ScribeStudio3dProject>()
                .eq(!admin, ScribeStudio3dProject::getUserId, userId)
                .eq(cleanMode != null && !"all".equalsIgnoreCase(cleanMode),
                        ScribeStudio3dProject::getPipelineMode, cleanMode)
                .eq(workId != null, ScribeStudio3dProject::getWorkId, workId)
                .orderByDesc(ScribeStudio3dProject::getUpdateTime, ScribeStudio3dProject::getId);

        List<ScribeStudio3dProject> projects = projectMapper.selectList(wrapper);
        if (projects.isEmpty()) {
            return List.of();
        }

        List<Studio3dProjectVO> assembled = assembleProjectVOs(projects);
        if (!StringUtils.hasText(keyword)) {
            return assembled;
        }
        String kw = keyword.trim().toLowerCase(Locale.ROOT);
        return assembled.stream()
                .filter(p -> containsIgnoreCase(p.getName(), kw)
                        || containsIgnoreCase(p.getDescription(), kw)
                        || containsIgnoreCase(p.getBlendFileName(), kw)
                        || containsIgnoreCase(p.getEpisodeLabel(), kw)
                        || p.getBoundAssets().stream().anyMatch(a -> containsIgnoreCase(a.getAssetName(), kw)))
                .toList();
    }

    /**
     * 查询单个 3D 场景工程详情
     *
     * @param id 3D 场景工程主键 ID
     * @return 3D 场景工程视图
     */
    @Override
    public Studio3dProjectVO getProject(Long id) {
        ScribeStudio3dProject entity = requireOwnedProject(id);
        return assembleProjectVOs(List.of(entity)).getFirst();
    }

    /**
     * 新建 3D 场景工程并校验可选关联作品归属
     *
     * @param req 创建请求体
     * @return 新建后的 3D 场景工程视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Studio3dProjectVO createProject(Studio3dProjectSaveRequest req) {
        Long userId = requireUserId();
        String pipelineMode = resolveVocab(req.getPipelineMode(), PIPELINE_MODES, "depth_ai_restyle", "出片路线");
        String defaultEngine = "blender_direct".equals(pipelineMode) ? "eevee_next" : "workbench_depth";
        String renderEngine = resolveVocab(req.getRenderEngine(), RENDER_ENGINES, defaultEngine, "渲染引擎");
        String aspectRatio = resolveVocab(req.getAspectRatio(), ASPECT_RATIOS, "9:16", "画幅比例");
        String status = resolveVocab(req.getStatus(), PROJECT_STATUSES, "blocking", "工程状态");
        int fps = req.getFps() != null ? req.getFps() : ("blender_direct".equals(pipelineMode) ? 24 : 16);

        WorkRef workRef = resolveWorkRef(req.getWorkId(), req.getWorkTitle());

        ScribeStudio3dProject entity = new ScribeStudio3dProject();
        entity.setUserId(userId);
        entity.setWorkId(workRef.workId());
        entity.setWorkTitle(workRef.workTitle());
        entity.setEpisodeLabel(trimToNull(req.getEpisodeLabel()));
        entity.setName(req.getName().trim());
        entity.setPipelineMode(pipelineMode);
        entity.setRenderEngine(renderEngine);
        entity.setAspectRatio(aspectRatio);
        entity.setFps(fps);
        entity.setBlenderVersion(StringUtils.hasText(req.getBlenderVersion())
                ? req.getBlenderVersion().trim()
                : "Blender 4.2 LTS");
        entity.setBlendFileName(trimToNull(req.getBlendFileName()));
        entity.setBlendFileSize(0L);
        entity.setStatus(status);
        entity.setDescription(req.getDescription() != null ? req.getDescription().trim() : "");
        entity.setBoundAssets(writeJson(cleanBoundAssets(req.getBoundAssets()), "[]"));

        projectMapper.insert(entity);
        log.info("3D 场景工程已创建, projectId={}, userId={}, mode={}, engine={}",
                entity.getId(), userId, pipelineMode, renderEngine);
        return getProject(entity.getId());
    }

    /**
     * 更新 3D 场景工程元信息与绑定资产
     *
     * @param id  3D 场景工程主键 ID
     * @param req 更新请求体
     * @return 更新后的 3D 场景工程视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Studio3dProjectVO updateProject(Long id, Studio3dProjectSaveRequest req) {
        ScribeStudio3dProject target = requireOwnedProject(id);
        WorkRef workRef = resolveWorkRef(req.getWorkId(), req.getWorkTitle());

        String pipelineMode = resolveVocab(req.getPipelineMode(), PIPELINE_MODES, target.getPipelineMode(), "出片路线");
        String renderEngine = resolveVocab(req.getRenderEngine(), RENDER_ENGINES, target.getRenderEngine(), "渲染引擎");
        String aspectRatio = resolveVocab(req.getAspectRatio(), ASPECT_RATIOS, target.getAspectRatio(), "画幅比例");
        String status = resolveVocab(req.getStatus(), PROJECT_STATUSES, target.getStatus(), "工程状态");
        int fps = req.getFps() != null ? req.getFps() : target.getFps();

        LambdaUpdateWrapper<ScribeStudio3dProject> wrapper = new LambdaUpdateWrapper<ScribeStudio3dProject>()
                .eq(ScribeStudio3dProject::getId, target.getId())
                .set(ScribeStudio3dProject::getName, req.getName().trim())
                .set(ScribeStudio3dProject::getWorkId, workRef.workId())
                .set(ScribeStudio3dProject::getWorkTitle, workRef.workTitle())
                .set(ScribeStudio3dProject::getEpisodeLabel, trimToNull(req.getEpisodeLabel()))
                .set(ScribeStudio3dProject::getPipelineMode, pipelineMode)
                .set(ScribeStudio3dProject::getRenderEngine, renderEngine)
                .set(ScribeStudio3dProject::getAspectRatio, aspectRatio)
                .set(ScribeStudio3dProject::getFps, fps)
                .set(ScribeStudio3dProject::getStatus, status)
                .set(ScribeStudio3dProject::getUpdateTime, LocalDateTime.now());

        if (StringUtils.hasText(req.getBlenderVersion())) {
            wrapper.set(ScribeStudio3dProject::getBlenderVersion, req.getBlenderVersion().trim());
        }
        if (req.getBlendFileName() != null) {
            wrapper.set(ScribeStudio3dProject::getBlendFileName, trimToNull(req.getBlendFileName()));
        }
        if (req.getDescription() != null) {
            wrapper.set(ScribeStudio3dProject::getDescription, req.getDescription().trim());
        }
        if (req.getBoundAssets() != null) {
            wrapper.set(ScribeStudio3dProject::getBoundAssets, writeJson(cleanBoundAssets(req.getBoundAssets()), "[]"));
        }

        projectMapper.update(new ScribeStudio3dProject(), wrapper);
        log.info("3D 场景工程已更新, projectId={}, mode={}, status={}", target.getId(), pipelineMode, status);
        return getProject(target.getId());
    }

    /**
     * 逻辑删除 3D 场景工程并级联删除工程下属镜头
     *
     * @param id 3D 场景工程主键 ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteProject(Long id) {
        ScribeStudio3dProject target = requireOwnedProject(id);
        shotMapper.delete(new LambdaQueryWrapper<ScribeStudio3dShot>()
                .eq(ScribeStudio3dShot::getProjectId, target.getId()));
        projectMapper.update(new ScribeStudio3dProject(), new LambdaUpdateWrapper<ScribeStudio3dProject>()
                .eq(ScribeStudio3dProject::getId, target.getId())
                .set(ScribeStudio3dProject::getDeleteTime, LocalDateTime.now()));
        projectMapper.deleteById(target.getId());
        log.info("3D 场景工程已删除, projectId={}, userId={}", target.getId(), target.getUserId());
    }

    /**
     * 上传 {@code .blend} 或 {@code .zip} 打包工程文件到对象存储
     *
     * @param projectId 3D 场景工程主键 ID
     * @param file      工程文件
     * @return 更新后的 3D 场景工程视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Studio3dProjectVO uploadBlendFile(Long projectId, MultipartFile file) {
        ScribeStudio3dProject project = requireOwnedProject(projectId);
        if (file == null || file.isEmpty()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请选择要上传的 .blend 或 .zip 工程文件");
        }
        if (file.getSize() > MAX_BLEND_FILE_BYTES) {
            throw new BizException(HttpStatus.BAD_REQUEST, "单个 Blender 工程文件不能超过 200MB");
        }
        String originalName = StringUtils.hasText(file.getOriginalFilename())
                ? file.getOriginalFilename().trim()
                : "scene.blend";
        String ext = extractExtension(originalName);
        if (!BLEND_EXTENSIONS.contains(ext)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "仅支持上传 .blend 或 .zip 格式的 Blender 工程包");
        }

        ObjectStorageService oss = objectStorageProvider != null ? objectStorageProvider.getIfAvailable() : null;
        if (oss == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "对象存储（MinIO/OSS）未启用，无法归档 Blender 工程文件");
        }

        String objectKey = String.format("scribe/studio3d/projects/%d/%d/%s%s",
                project.getUserId(), project.getId(), UUID.randomUUID().toString().replace("-", ""), ext);
        String contentType = ".zip".equals(ext) ? "application/zip" : "application/octet-stream";

        String url;
        try (InputStream in = file.getInputStream()) {
            url = oss.upload(publicBucket, in, objectKey, contentType, file.getSize());
        } catch (IOException e) {
            log.error("上传 Blender 工程文件失败, projectId={}, fileName={}", project.getId(), originalName, e);
            throw new BizException("上传 Blender 工程文件失败：" + originalName);
        }

        projectMapper.update(new ScribeStudio3dProject(), new LambdaUpdateWrapper<ScribeStudio3dProject>()
                .eq(ScribeStudio3dProject::getId, project.getId())
                .set(ScribeStudio3dProject::getBlendFileName, originalName)
                .set(ScribeStudio3dProject::getBlendFileUrl, url)
                .set(ScribeStudio3dProject::getBlendFileSize, file.getSize())
                .set(ScribeStudio3dProject::getUpdateTime, LocalDateTime.now()));

        log.info("Blender 工程文件归档成功, projectId={}, fileName={}, bytes={}",
                project.getId(), originalName, file.getSize());
        return getProject(project.getId());
    }

    /**
     * 在 3D 场景工程下新增一条镜头编排
     *
     * @param projectId 3D 场景工程主键 ID
     * @param req       镜头保存请求体
     * @return 更新后的 3D 场景工程视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Studio3dProjectVO addShot(Long projectId, Studio3dShotSaveRequest req) {
        ScribeStudio3dProject project = requireOwnedProject(projectId);
        List<ScribeStudio3dShot> existing = shotMapper.selectList(
                new LambdaQueryWrapper<ScribeStudio3dShot>()
                        .eq(ScribeStudio3dShot::getProjectId, project.getId())
                        .orderByAsc(ScribeStudio3dShot::getSortOrder, ScribeStudio3dShot::getId));

        int nextSort = existing.isEmpty()
                ? SHOT_SORT_STEP
                : (existing.getLast().getSortOrder() == null ? existing.size() * SHOT_SORT_STEP : existing.getLast().getSortOrder()) + SHOT_SORT_STEP;
        int startFrame = req.getStartFrame() != null ? req.getStartFrame() : 1;
        int endFrame = req.getEndFrame() != null ? Math.max(startFrame + 1, req.getEndFrame()) : startFrame + project.getFps() * 5 - 1;
        String shotNo = StringUtils.hasText(req.getShotNo())
                ? req.getShotNo().trim()
                : String.format("S%02d", existing.size() + 1);
        String status = resolveVocab(req.getStatus(), SHOT_STATUSES, "draft", "镜头状态");

        ScribeStudio3dShot shot = new ScribeStudio3dShot();
        shot.setProjectId(project.getId());
        shot.setUserId(project.getUserId());
        shot.setSortOrder(nextSort);
        shot.setShotNo(shotNo);
        shot.setTitle(req.getTitle().trim());
        shot.setStartFrame(startFrame);
        shot.setEndFrame(endFrame);
        shot.setCameraMove(StringUtils.hasText(req.getCameraMove()) ? req.getCameraMove().trim() : "固定机位");
        shot.setMotionNote(trimToNull(req.getMotionNote()));
        shot.setLinkedEpisodeId(req.getLinkedEpisodeId());
        shot.setLinkedShotId(req.getLinkedShotId());
        shot.setStatus(status);
        shotMapper.insert(shot);

        touchProject(project.getId());
        log.info("3D 镜头已添加, projectId={}, shotId={}, shotNo={}, frames={}-{}",
                project.getId(), shot.getId(), shotNo, startFrame, endFrame);
        return getProject(project.getId());
    }

    /**
     * 更新 3D 场景工程下的单条镜头编排
     *
     * @param projectId 3D 场景工程主键 ID
     * @param shotId    3D 镜头主键 ID
     * @param req       镜头保存请求体
     * @return 更新后的 3D 场景工程视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Studio3dProjectVO updateShot(Long projectId, Long shotId, Studio3dShotSaveRequest req) {
        ScribeStudio3dProject project = requireOwnedProject(projectId);
        ScribeStudio3dShot target = shotMapper.selectById(shotId);
        if (target == null || !Objects.equals(target.getProjectId(), project.getId())) {
            throw new BizException(HttpStatus.NOT_FOUND, "3D 镜头不存在");
        }
        int startFrame = req.getStartFrame() != null ? req.getStartFrame() : target.getStartFrame();
        int endFrame = req.getEndFrame() != null ? Math.max(startFrame + 1, req.getEndFrame()) : target.getEndFrame();
        String status = resolveVocab(req.getStatus(), SHOT_STATUSES, target.getStatus(), "镜头状态");

        shotMapper.update(new ScribeStudio3dShot(), new LambdaUpdateWrapper<ScribeStudio3dShot>()
                .eq(ScribeStudio3dShot::getId, target.getId())
                .eq(ScribeStudio3dShot::getProjectId, project.getId())
                .set(ScribeStudio3dShot::getShotNo, StringUtils.hasText(req.getShotNo()) ? req.getShotNo().trim() : target.getShotNo())
                .set(ScribeStudio3dShot::getTitle, req.getTitle().trim())
                .set(ScribeStudio3dShot::getStartFrame, startFrame)
                .set(ScribeStudio3dShot::getEndFrame, endFrame)
                .set(ScribeStudio3dShot::getCameraMove, StringUtils.hasText(req.getCameraMove()) ? req.getCameraMove().trim() : "固定机位")
                .set(ScribeStudio3dShot::getMotionNote, trimToNull(req.getMotionNote()))
                .set(ScribeStudio3dShot::getLinkedEpisodeId, req.getLinkedEpisodeId())
                .set(ScribeStudio3dShot::getLinkedShotId, req.getLinkedShotId())
                .set(ScribeStudio3dShot::getStatus, status)
                .set(ScribeStudio3dShot::getUpdateTime, LocalDateTime.now()));

        touchProject(project.getId());
        log.info("3D 镜头已更新, projectId={}, shotId={}, linkedShotId={}",
                project.getId(), target.getId(), req.getLinkedShotId());
        return getProject(project.getId());
    }

    /**
     * 删除 3D 场景工程内的单条镜头
     *
     * @param projectId 3D 场景工程主键 ID
     * @param shotId    3D 镜头主键 ID
     * @return 更新后的 3D 场景工程视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Studio3dProjectVO deleteShot(Long projectId, Long shotId) {
        ScribeStudio3dProject project = requireOwnedProject(projectId);
        ScribeStudio3dShot target = shotMapper.selectById(shotId);
        if (target == null || !Objects.equals(target.getProjectId(), project.getId())) {
            throw new BizException(HttpStatus.NOT_FOUND, "3D 镜头不存在");
        }
        shotMapper.deleteById(target.getId());
        touchProject(project.getId());
        log.info("3D 镜头已移除, projectId={}, shotId={}", project.getId(), target.getId());
        return getProject(project.getId());
    }

    /**
     * 查询当前作者名下的 3D 渲染与出片任务队列
     *
     * @param pipelineMode 可选出片路线筛选
     * @param status       可选状态筛选
     * @param projectId    可选工程 ID 筛选
     * @return 按创建时间倒序排列的渲染任务列表
     */
    @Override
    public List<Studio3dRenderJobVO> listRenderJobs(String pipelineMode, String status, Long projectId) {
        Long userId = requireUserId();
        boolean admin = isAdmin(userId);
        String cleanMode = StringUtils.hasText(pipelineMode) ? pipelineMode.trim() : null;
        String cleanStatus = StringUtils.hasText(status) ? status.trim() : null;
        if (cleanMode != null && !"all".equalsIgnoreCase(cleanMode) && !PIPELINE_MODES.contains(cleanMode)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "不支持的出片路线：" + cleanMode);
        }
        if (cleanStatus != null && !"all".equalsIgnoreCase(cleanStatus) && !RENDER_STATUSES.contains(cleanStatus)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "不支持的任务状态：" + cleanStatus);
        }

        List<ScribeStudio3dRenderJob> jobs = renderJobMapper.selectList(
                new LambdaQueryWrapper<ScribeStudio3dRenderJob>()
                        .eq(!admin, ScribeStudio3dRenderJob::getUserId, userId)
                        .eq(cleanMode != null && !"all".equalsIgnoreCase(cleanMode),
                                ScribeStudio3dRenderJob::getPipelineMode, cleanMode)
                        .eq(cleanStatus != null && !"all".equalsIgnoreCase(cleanStatus),
                                ScribeStudio3dRenderJob::getStatus, cleanStatus)
                        .eq(projectId != null, ScribeStudio3dRenderJob::getProjectId, projectId)
                        .orderByDesc(ScribeStudio3dRenderJob::getCreateTime, ScribeStudio3dRenderJob::getId));

        if (jobs.isEmpty()) {
            return List.of();
        }
        return assembleRenderJobVOs(jobs);
    }

    /**
     * 新建一条 3D 渲染任务并按出片路线初始化产物槽位清单
     *
     * @param req 创建请求体
     * @return 新建后的渲染任务视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Studio3dRenderJobVO createRenderJob(Studio3dRenderCreateRequest req) {
        ScribeStudio3dProject project = requireOwnedProject(req.getProjectId());
        ScribeStudio3dShot shot = null;
        if (req.getShotId() != null) {
            shot = shotMapper.selectById(req.getShotId());
            if (shot == null || !Objects.equals(shot.getProjectId(), project.getId())) {
                throw new BizException(HttpStatus.NOT_FOUND, "指定的 3D 镜头不存在或不属于该工程");
            }
        }

        String pipelineMode = resolveVocab(req.getPipelineMode(), PIPELINE_MODES, project.getPipelineMode(), "出片路线");
        String renderEngine = resolveVocab(req.getRenderEngine(), RENDER_ENGINES, project.getRenderEngine(), "渲染引擎");
        int fps = req.getFps() != null ? req.getFps() : project.getFps();
        int samples = req.getSamples() != null
                ? req.getSamples()
                : ("cycles".equals(renderEngine) ? 128 : "eevee_next".equals(renderEngine) ? 64 : 16);
        String resolution = StringUtils.hasText(req.getResolution())
                ? req.getResolution().trim().replace("×", "x")
                : defaultResolution(project.getAspectRatio());
        String shotLabel = StringUtils.hasText(req.getShotLabel())
                ? req.getShotLabel().trim()
                : (shot != null ? shot.getShotNo() + " · " + shot.getTitle() : "整工程渲染序列");

        String slug = buildFileSlug(shot != null ? shot.getShotNo() : "proj" + project.getId());
        List<Studio3dRenderJobVO.OutputItem> initialOutputs = buildDefaultOutputs(pipelineMode, slug);

        ScribeStudio3dRenderJob entity = new ScribeStudio3dRenderJob();
        entity.setUserId(project.getUserId());
        entity.setProjectId(project.getId());
        entity.setProjectName(project.getName());
        entity.setShotId(shot != null ? shot.getId() : null);
        entity.setShotLabel(shotLabel);
        entity.setWorkId(project.getWorkId());
        entity.setWorkTitle(project.getWorkTitle());
        entity.setPipelineMode(pipelineMode);
        entity.setRenderEngine(renderEngine);
        entity.setResolution(resolution);
        entity.setFps(fps);
        entity.setSamples(samples);
        entity.setStatus("queued");
        entity.setProgress(0);
        entity.setOutputs(writeJson(initialOutputs, "[]"));

        renderJobMapper.insert(entity);
        log.info("3D 渲染任务已创建, jobId={}, projectId={}, shotId={}, mode={}, engine={}",
                entity.getId(), project.getId(), entity.getShotId(), pipelineMode, renderEngine);
        return assembleRenderJobVOs(List.of(entity)).getFirst();
    }

    /**
     * 更新 3D 渲染任务状态与实时进度，并联动更新 3D 工程/镜头状态
     *
     * @param jobId 渲染任务主键 ID
     * @param req   状态更新请求体
     * @return 更新后的渲染任务视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Studio3dRenderJobVO updateRenderJobStatus(Long jobId, Studio3dRenderStatusRequest req) {
        ScribeStudio3dRenderJob job = requireOwnedRenderJob(jobId);
        String nextStatus = resolveVocab(req.getStatus(), RENDER_STATUSES, job.getStatus(), "任务状态");
        int nextProgress = req.getProgress() != null
                ? req.getProgress()
                : ("succeeded".equals(nextStatus) ? 100 : "queued".equals(nextStatus) ? 0 : job.getProgress());
        String errorMessage = "failed".equals(nextStatus) ? trimToNull(req.getErrorMessage()) : null;

        renderJobMapper.update(new ScribeStudio3dRenderJob(), new LambdaUpdateWrapper<ScribeStudio3dRenderJob>()
                .eq(ScribeStudio3dRenderJob::getId, job.getId())
                .set(ScribeStudio3dRenderJob::getStatus, nextStatus)
                .set(ScribeStudio3dRenderJob::getProgress, nextProgress)
                .set(ScribeStudio3dRenderJob::getErrorMessage, errorMessage)
                .set(ScribeStudio3dRenderJob::getUpdateTime, LocalDateTime.now()));

        syncParentStatusesAfterRender(job, nextStatus);
        log.info("3D 渲染任务状态更新, jobId={}, fromStatus={}, toStatus={}, progress={}",
                job.getId(), job.getStatus(), nextStatus, nextProgress);

        ScribeStudio3dRenderJob refreshed = renderJobMapper.selectById(job.getId());
        return assembleRenderJobVOs(List.of(refreshed)).getFirst();
    }

    /**
     * 上传单个渲染产物至对象存储并写回任务产物清单
     *
     * @param jobId         渲染任务主键 ID
     * @param kind          产物类型：final_video / previs_video / depth_video / depth_frame0
     * @param file          上传的二进制媒体文件
     * @param label         可选展示名称
     * @param markSucceeded 是否同步标记任务完成
     * @return 更新后的渲染任务视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Studio3dRenderJobVO uploadRenderOutput(Long jobId,
                                                  String kind,
                                                  MultipartFile file,
                                                  String label,
                                                  boolean markSucceeded) {
        ScribeStudio3dRenderJob job = requireOwnedRenderJob(jobId);
        if (file == null || file.isEmpty()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "上传产物文件不能为空");
        }
        String cleanKind = resolveVocab(kind, OUTPUT_KINDS, null, "渲染产物类型");
        if (cleanKind == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "必须指定渲染产物类型（final_video / previs_video / depth_video / depth_frame0）");
        }

        ScribeMediaUploadVO uploaded = mediaStorageService.uploadMultipart(
                file, job.getUserId(), job.getWorkId(), "studio3d");
        boolean expectsImage = "depth_frame0".equals(cleanKind);
        if (expectsImage && !"image".equals(uploaded.getMediaKind())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "首帧深度图（depth_frame0）必须是 PNG/JPEG/WebP 图片格式");
        }
        if (!expectsImage && !"video".equals(uploaded.getMediaKind())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "该产物槽位（" + cleanKind + "）必须是 MP4/WebM/MOV 视频格式");
        }

        List<Studio3dRenderJobVO.OutputItem> outputs = new ArrayList<>(readOutputItems(job.getOutputs()));
        String displayLabel = StringUtils.hasText(label)
                ? label.trim()
                : OUTPUT_KIND_LABELS.getOrDefault(cleanKind, cleanKind);
        String fileName = StringUtils.hasText(file.getOriginalFilename())
                ? file.getOriginalFilename().trim()
                : uploaded.getFileName();
        String nowIso = LocalDateTime.now().toString();

        Studio3dRenderJobVO.OutputItem matched = outputs.stream()
                .filter(o -> cleanKind.equals(o.getKind()))
                .findFirst()
                .orElse(null);
        if (matched == null) {
            matched = new Studio3dRenderJobVO.OutputItem();
            matched.setKind(cleanKind);
            outputs.add(matched);
        }
        matched.setLabel(displayLabel);
        matched.setFileName(fileName);
        matched.setUrl(uploaded.getUrl());
        matched.setFileSize(uploaded.getSizeBytes() != null ? uploaded.getSizeBytes() : file.getSize());
        matched.setUploadedAt(nowIso);

        long uploadedCount = outputs.stream().filter(o -> StringUtils.hasText(o.getUrl())).count();
        boolean allUploaded = !outputs.isEmpty() && uploadedCount == outputs.size();
        String nextStatus = job.getStatus();
        int nextProgress = job.getProgress() != null ? job.getProgress() : 0;
        if (markSucceeded || allUploaded) {
            nextStatus = "succeeded";
            nextProgress = 100;
        } else if ("queued".equals(nextStatus) || nextProgress < 90) {
            nextStatus = "running";
            nextProgress = Math.max(nextProgress, (int) Math.round(uploadedCount * 90.0 / Math.max(1, outputs.size())));
        }

        renderJobMapper.update(new ScribeStudio3dRenderJob(), new LambdaUpdateWrapper<ScribeStudio3dRenderJob>()
                .eq(ScribeStudio3dRenderJob::getId, job.getId())
                .set(ScribeStudio3dRenderJob::getOutputs, writeJson(outputs, "[]"))
                .set(ScribeStudio3dRenderJob::getStatus, nextStatus)
                .set(ScribeStudio3dRenderJob::getProgress, nextProgress)
                .set(ScribeStudio3dRenderJob::getErrorMessage, null)
                .set(ScribeStudio3dRenderJob::getUpdateTime, LocalDateTime.now()));

        syncParentStatusesAfterRender(job, nextStatus);
        log.info("3D 渲染产物已归档 MinIO, jobId={}, kind={}, fileName={}, status={}, progress={}",
                job.getId(), cleanKind, fileName, nextStatus, nextProgress);

        ScribeStudio3dRenderJob refreshed = renderJobMapper.selectById(job.getId());
        return assembleRenderJobVOs(List.of(refreshed)).getFirst();
    }

    /**
     * 将 3D 渲染任务已上传的产物一键投递到作品分镜镜头抽卡池（Takes）
     *
     * @param jobId 渲染任务主键 ID
     * @param req   回写目标与筛选参数
     * @return 回执映射（含 job、shot、pushedCount）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> pushOutputsToStoryboard(Long jobId, Studio3dPushToStoryboardRequest req) {
        ScribeStudio3dRenderJob job = requireOwnedRenderJob(jobId);
        List<Studio3dRenderJobVO.OutputItem> allUploaded = readOutputItems(job.getOutputs()).stream()
                .filter(o -> StringUtils.hasText(o.getUrl()))
                .toList();
        if (allUploaded.isEmpty()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "当前渲染任务还没有已上传的产物文件，请先上传视频或深度图");
        }

        Set<String> filterKinds = req.getOutputKinds() == null || req.getOutputKinds().isEmpty()
                ? Collections.emptySet()
                : req.getOutputKinds().stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        List<Studio3dRenderJobVO.OutputItem> selectedOutputs = filterKinds.isEmpty()
                ? allUploaded
                : allUploaded.stream().filter(o -> filterKinds.contains(o.getKind())).toList();
        if (selectedOutputs.isEmpty()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "所选产物槽位尚未上传文件，请勾选已上传的产物");
        }

        String depthPosterUrl = allUploaded.stream()
                .filter(o -> "depth_frame0".equals(o.getKind()) && StringUtils.hasText(o.getUrl()))
                .map(Studio3dRenderJobVO.OutputItem::getUrl)
                .findFirst()
                .orElse(null);

        boolean selectTake = req.getSelect() == null || Boolean.TRUE.equals(req.getSelect());
        String modelTag = "Blender 3D · " + job.getRenderEngine();
        String baseNote = StringUtils.hasText(req.getNote())
                ? req.getNote().trim()
                : ("来自 3D 工程「" + job.getProjectName() + "」· " + job.getShotLabel());

        StoryboardShotVO latestShot = null;
        int pushedCount = 0;
        for (Studio3dRenderJobVO.OutputItem out : selectedOutputs) {
            String takeKind = mapOutputKindToTakeKind(out.getKind());
            ShotTakeDTO take = new ShotTakeDTO();
            take.setKind(takeKind);
            take.setLabel(buildTakeLabel(out, job));
            take.setModel(modelTag);
            take.setNote(baseNote);
            if ("depth_frame0".equals(out.getKind())) {
                take.setImageUrl(out.getUrl());
            } else {
                take.setVideoUrl(out.getUrl());
                if (StringUtils.hasText(depthPosterUrl)) {
                    take.setImageUrl(depthPosterUrl);
                }
            }
            latestShot = plotService.appendShotTake(
                    req.getWorkId(), req.getEpisodeId(), req.getShotId(), take, selectTake, null);
            pushedCount++;
        }

        LocalDateTime now = LocalDateTime.now();
        renderJobMapper.update(new ScribeStudio3dRenderJob(), new LambdaUpdateWrapper<ScribeStudio3dRenderJob>()
                .eq(ScribeStudio3dRenderJob::getId, job.getId())
                .set(ScribeStudio3dRenderJob::getWorkId, req.getWorkId())
                .set(ScribeStudio3dRenderJob::getPushedEpisodeId, req.getEpisodeId())
                .set(ScribeStudio3dRenderJob::getPushedShotId, req.getShotId())
                .set(ScribeStudio3dRenderJob::getPushedAt, now)
                .set(ScribeStudio3dRenderJob::getUpdateTime, now));

        // 同步反写 3D 镜头的默认分镜映射，方便下次一键投递
        if (job.getShotId() != null) {
            shotMapper.update(new ScribeStudio3dShot(), new LambdaUpdateWrapper<ScribeStudio3dShot>()
                    .eq(ScribeStudio3dShot::getId, job.getShotId())
                    .set(ScribeStudio3dShot::getLinkedEpisodeId, req.getEpisodeId())
                    .set(ScribeStudio3dShot::getLinkedShotId, req.getShotId())
                    .set(ScribeStudio3dShot::getUpdateTime, now));
        }

        log.info("3D 渲染产物已回写分镜抽卡池, jobId={}, workId={}, episodeId={}, shotId={}, pushedCount={}",
                job.getId(), req.getWorkId(), req.getEpisodeId(), req.getShotId(), pushedCount);

        ScribeStudio3dRenderJob refreshed = renderJobMapper.selectById(job.getId());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("job", assembleRenderJobVOs(List.of(refreshed)).getFirst());
        result.put("shot", latestShot);
        result.put("pushedCount", pushedCount);
        return result;
    }

    /**
     * 逻辑删除一条 3D 渲染任务
     *
     * @param jobId 渲染任务主键 ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteRenderJob(Long jobId) {
        ScribeStudio3dRenderJob job = requireOwnedRenderJob(jobId);
        renderJobMapper.deleteById(job.getId());
        log.info("3D 渲染任务已删除, jobId={}, projectId={}", job.getId(), job.getProjectId());
    }

    // =========================================================================
    // 内部组装与辅助方法
    // =========================================================================

    /**
     * 批量组装 3D 场景工程及其下属有序镜头视图
     *
     * @param projects 工程实体列表
     * @return 工程视图列表
     */
    private List<Studio3dProjectVO> assembleProjectVOs(List<ScribeStudio3dProject> projects) {
        List<Long> projectIds = projects.stream().map(ScribeStudio3dProject::getId).toList();
        Map<Long, List<ScribeStudio3dShot>> shotsByProject = shotMapper.selectList(
                        new LambdaQueryWrapper<ScribeStudio3dShot>()
                                .in(ScribeStudio3dShot::getProjectId, projectIds)
                                .orderByAsc(ScribeStudio3dShot::getSortOrder, ScribeStudio3dShot::getId))
                .stream()
                .collect(Collectors.groupingBy(ScribeStudio3dShot::getProjectId));

        return projects.stream().map(p -> {
            Studio3dProjectVO vo = new Studio3dProjectVO();
            vo.setId(String.valueOf(p.getId()));
            vo.setName(p.getName());
            vo.setWorkId(p.getWorkId() != null ? String.valueOf(p.getWorkId()) : null);
            vo.setWorkTitle(p.getWorkTitle());
            vo.setEpisodeLabel(p.getEpisodeLabel());
            vo.setPipelineMode(p.getPipelineMode());
            vo.setRenderEngine(p.getRenderEngine());
            vo.setAspectRatio(p.getAspectRatio());
            vo.setFps(p.getFps());
            vo.setBlenderVersion(p.getBlenderVersion());
            vo.setBlendFileName(p.getBlendFileName());
            vo.setBlendFileUrl(p.getBlendFileUrl());
            vo.setBlendFileSize(p.getBlendFileSize());
            vo.setStatus(p.getStatus());
            vo.setDescription(p.getDescription() != null ? p.getDescription() : "");
            vo.setBoundAssets(readBoundAssets(p.getBoundAssets()));
            vo.setShots(shotsByProject.getOrDefault(p.getId(), Collections.emptyList()).stream()
                    .map(this::toShotVO)
                    .toList());
            vo.setCreatedAt(p.getCreateTime());
            vo.setUpdatedAt(p.getUpdateTime());
            return vo;
        }).toList();
    }

    /**
     * 批量组装 3D 渲染任务视图并补全所属工程与镜头帧区间上下文
     *
     * @param jobs 渲染任务实体列表
     * @return 渲染任务视图列表
     */
    private List<Studio3dRenderJobVO> assembleRenderJobVOs(List<ScribeStudio3dRenderJob> jobs) {
        Set<Long> projectIds = jobs.stream()
                .map(ScribeStudio3dRenderJob::getProjectId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, ScribeStudio3dProject> projectMap = projectIds.isEmpty()
                ? Collections.emptyMap()
                : projectMapper.selectBatchIds(projectIds).stream()
                .collect(Collectors.toMap(ScribeStudio3dProject::getId, p -> p, (a, b) -> a));

        Set<Long> shotIds = jobs.stream()
                .map(ScribeStudio3dRenderJob::getShotId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, ScribeStudio3dShot> shotMap = shotIds.isEmpty()
                ? Collections.emptyMap()
                : shotMapper.selectBatchIds(shotIds).stream()
                .collect(Collectors.toMap(ScribeStudio3dShot::getId, s -> s, (a, b) -> a));

        return jobs.stream().map(j -> {
            ScribeStudio3dProject proj = projectMap.get(j.getProjectId());
            ScribeStudio3dShot shot = j.getShotId() != null ? shotMap.get(j.getShotId()) : null;
            Studio3dRenderJobVO vo = new Studio3dRenderJobVO();
            vo.setId(String.valueOf(j.getId()));
            vo.setProjectId(String.valueOf(j.getProjectId()));
            vo.setProjectName(j.getProjectName());
            vo.setBlendFileName(proj != null ? proj.getBlendFileName() : null);
            vo.setBlendFileUrl(proj != null ? proj.getBlendFileUrl() : null);
            vo.setAspectRatio(proj != null ? proj.getAspectRatio() : "9:16");
            vo.setShotId(j.getShotId() != null ? String.valueOf(j.getShotId()) : null);
            vo.setShotNo(shot != null ? shot.getShotNo() : null);
            vo.setShotLabel(j.getShotLabel());
            vo.setStartFrame(shot != null ? shot.getStartFrame() : null);
            vo.setEndFrame(shot != null ? shot.getEndFrame() : null);
            vo.setLinkedEpisodeId(shot != null && shot.getLinkedEpisodeId() != null
                    ? String.valueOf(shot.getLinkedEpisodeId()) : null);
            vo.setLinkedShotId(shot != null && shot.getLinkedShotId() != null
                    ? String.valueOf(shot.getLinkedShotId()) : null);
            vo.setWorkId(j.getWorkId() != null ? String.valueOf(j.getWorkId()) : null);
            vo.setWorkTitle(j.getWorkTitle());
            vo.setPipelineMode(j.getPipelineMode());
            vo.setRenderEngine(j.getRenderEngine());
            vo.setResolution(j.getResolution());
            vo.setFps(j.getFps());
            vo.setSamples(j.getSamples());
            vo.setStatus(j.getStatus());
            vo.setProgress(j.getProgress() != null ? j.getProgress() : 0);
            vo.setOutputs(readOutputItems(j.getOutputs()));
            vo.setErrorMessage(j.getErrorMessage());
            vo.setPushedEpisodeId(j.getPushedEpisodeId() != null ? String.valueOf(j.getPushedEpisodeId()) : null);
            vo.setPushedShotId(j.getPushedShotId() != null ? String.valueOf(j.getPushedShotId()) : null);
            vo.setPushedAt(j.getPushedAt());
            vo.setCreatedAt(j.getCreateTime());
            vo.setUpdatedAt(j.getUpdateTime());
            return vo;
        }).toList();
    }

    /**
     * 将 3D 镜头实体转换为视图项
     *
     * @param s 3D 镜头实体
     * @return 镜头视图项
     */
    private Studio3dProjectVO.ShotItem toShotVO(ScribeStudio3dShot s) {
        Studio3dProjectVO.ShotItem vo = new Studio3dProjectVO.ShotItem();
        vo.setId(String.valueOf(s.getId()));
        vo.setShotNo(s.getShotNo());
        vo.setTitle(s.getTitle());
        vo.setStartFrame(s.getStartFrame());
        vo.setEndFrame(s.getEndFrame());
        vo.setCameraMove(s.getCameraMove() != null ? s.getCameraMove() : "固定机位");
        vo.setMotionNote(s.getMotionNote());
        vo.setLinkedEpisodeId(s.getLinkedEpisodeId() != null ? String.valueOf(s.getLinkedEpisodeId()) : null);
        vo.setLinkedShotId(s.getLinkedShotId() != null ? String.valueOf(s.getLinkedShotId()) : null);
        vo.setStatus(s.getStatus());
        return vo;
    }

    /**
     * 当渲染任务推进为 running / succeeded 时，联动同步所属 3D 镜头与 3D 工程状态
     *
     * @param job        渲染任务实体
     * @param nextStatus 渲染任务新状态
     */
    private void syncParentStatusesAfterRender(ScribeStudio3dRenderJob job, String nextStatus) {
        LocalDateTime now = LocalDateTime.now();
        if ("running".equals(nextStatus)) {
            projectMapper.update(new ScribeStudio3dProject(), new LambdaUpdateWrapper<ScribeStudio3dProject>()
                    .eq(ScribeStudio3dProject::getId, job.getProjectId())
                    .set(ScribeStudio3dProject::getStatus, "rendering")
                    .set(ScribeStudio3dProject::getUpdateTime, now));
            return;
        }
        if ("succeeded".equals(nextStatus)) {
            if (job.getShotId() != null) {
                String shotStatus = "blender_direct".equals(job.getPipelineMode()) ? "rendered" : "exported";
                shotMapper.update(new ScribeStudio3dShot(), new LambdaUpdateWrapper<ScribeStudio3dShot>()
                        .eq(ScribeStudio3dShot::getId, job.getShotId())
                        .set(ScribeStudio3dShot::getStatus, shotStatus)
                        .set(ScribeStudio3dShot::getUpdateTime, now));
            }
            projectMapper.update(new ScribeStudio3dProject(), new LambdaUpdateWrapper<ScribeStudio3dProject>()
                    .eq(ScribeStudio3dProject::getId, job.getProjectId())
                    .set(ScribeStudio3dProject::getStatus, "done")
                    .set(ScribeStudio3dProject::getUpdateTime, now));
        }
    }

    /**
     * 刷新 3D 场景工程更新时间
     *
     * @param projectId 工程 ID
     */
    private void touchProject(Long projectId) {
        projectMapper.update(new ScribeStudio3dProject(), new LambdaUpdateWrapper<ScribeStudio3dProject>()
                .eq(ScribeStudio3dProject::getId, projectId)
                .set(ScribeStudio3dProject::getUpdateTime, LocalDateTime.now()));
    }

    /**
     * 校验并返回当前作者有权限操作的 3D 场景工程
     *
     * @param projectId 工程 ID
     * @return 工程实体
     */
    private ScribeStudio3dProject requireOwnedProject(Long projectId) {
        Long userId = requireUserId();
        ScribeStudio3dProject entity = projectMapper.selectById(projectId);
        if (entity == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "3D 场景工程不存在");
        }
        if (!isAdmin(userId) && !Objects.equals(entity.getUserId(), userId)) {
            throw new BizException(HttpStatus.FORBIDDEN, "无权操作该 3D 场景工程");
        }
        return entity;
    }

    /**
     * 校验并返回当前作者有权限操作的 3D 渲染任务
     *
     * @param jobId 渲染任务 ID
     * @return 渲染任务实体
     */
    private ScribeStudio3dRenderJob requireOwnedRenderJob(Long jobId) {
        Long userId = requireUserId();
        ScribeStudio3dRenderJob entity = renderJobMapper.selectById(jobId);
        if (entity == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "3D 渲染任务不存在");
        }
        if (!isAdmin(userId) && !Objects.equals(entity.getUserId(), userId)) {
            throw new BizException(HttpStatus.FORBIDDEN, "无权操作该 3D 渲染任务");
        }
        return entity;
    }

    /**
     * 校验可选关联作品归属并解析真实作品标题
     *
     * @param workId    关联作品 ID（可空）
     * @param workTitle 前端传入作品标题（可空）
     * @return 校准后的作品引用记录
     */
    private WorkRef resolveWorkRef(Long workId, String workTitle) {
        if (workId == null) {
            return new WorkRef(null, null);
        }
        if (workGuard != null) {
            ScribeWork work = workGuard.requireOwnedWork(workId);
            return new WorkRef(work.getId(), work.getTitle());
        }
        return new WorkRef(workId, trimToNull(workTitle));
    }

    /**
     * 判断当前用户是否为管理员
     *
     * @param userId 用户 ID
     * @return true 表示管理员
     */
    private boolean isAdmin(Long userId) {
        return workGuard != null && workGuard.isAdmin(userId);
    }

    /**
     * 获取当前已认证用户 ID
     *
     * @return 当前用户 ID
     */
    private static Long requireUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BizException(HttpStatus.UNAUTHORIZED, "未登录或 API Key 无效");
        }
        return userId;
    }

    /**
     * 校验受控词表取值，空白时使用默认值
     *
     * @param raw          输入值
     * @param allowed      合法取值集合
     * @param defaultValue 默认取值
     * @param fieldName    字段名称
     * @return 规范化后的合法值
     */
    private static String resolveVocab(String raw, Set<String> allowed, String defaultValue, String fieldName) {
        if (!StringUtils.hasText(raw)) {
            return defaultValue;
        }
        String trimmed = raw.trim();
        if (!allowed.contains(trimmed)) {
            throw new BizException(HttpStatus.BAD_REQUEST, fieldName + "取值不合法：" + trimmed);
        }
        return trimmed;
    }

    /**
     * 按出片路线构造默认期望产物槽位清单
     *
     * @param pipelineMode 出片路线
     * @param slug         文件名前缀
     * @return 初始化产物槽位列表
     */
    private static List<Studio3dRenderJobVO.OutputItem> buildDefaultOutputs(String pipelineMode, String slug) {
        List<Studio3dRenderJobVO.OutputItem> list = new ArrayList<>();
        if ("depth_ai_restyle".equals(pipelineMode)) {
            list.add(outputSlot("previs_video", "灰模预演视频", slug + "_preview.mp4"));
            list.add(outputSlot("depth_video", "Depth 深度视频", slug + "_depth.mp4"));
            list.add(outputSlot("depth_frame0", "首帧深度图", slug + "_frame0_depth.png"));
        } else {
            list.add(outputSlot("final_video", "3D 直出成片", slug + "_final.mp4"));
        }
        return list;
    }

    /**
     * 创建未上传状态的单个产物槽位
     *
     * @param kind     槽位类型
     * @param label    展示标签
     * @param fileName 建议文件名
     * @return 产物视图项
     */
    private static Studio3dRenderJobVO.OutputItem outputSlot(String kind, String label, String fileName) {
        Studio3dRenderJobVO.OutputItem item = new Studio3dRenderJobVO.OutputItem();
        item.setKind(kind);
        item.setLabel(label);
        item.setFileName(fileName);
        return item;
    }

    /**
     * 将 3D 渲染产物槽位类型映射为分镜抽卡池（ShotTake）素材类型
     *
     * @param outputKind 3D 渲染产物槽位类型
     * @return 分镜 Take 类型编码
     */
    private static String mapOutputKindToTakeKind(String outputKind) {
        return switch (outputKind) {
            case "final_video" -> "video";
            case "previs_video" -> "previs_video";
            case "depth_video" -> "depth_video";
            case "depth_frame0" -> "depth_frame0";
            default -> "video";
        };
    }

    /**
     * 为投递到分镜抽卡池的 3D 产物构造易读标签
     *
     * @param out 产物项
     * @param job 所属渲染任务
     * @return Take 标签文案
     */
    private static String buildTakeLabel(Studio3dRenderJobVO.OutputItem out, ScribeStudio3dRenderJob job) {
        String base = StringUtils.hasText(out.getLabel())
                ? out.getLabel().trim()
                : OUTPUT_KIND_LABELS.getOrDefault(out.getKind(), out.getKind());
        return "3D · " + base + " (" + job.getResolution() + ")";
    }

    /**
     * 按画幅比例推导默认渲染分辨率
     *
     * @param aspectRatio 画幅比例
     * @return 默认分辨率字符串
     */
    private static String defaultResolution(String aspectRatio) {
        return switch (aspectRatio != null ? aspectRatio : "9:16") {
            case "16:9" -> "1280x720";
            case "1:1" -> "1024x1024";
            default -> "720x1280";
        };
    }

    /**
     * 生成安全文件名前缀
     *
     * @param raw 原始名称
     * @return 清洗后的前缀
     */
    private static String buildFileSlug(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "shot";
        }
        String cleaned = raw.trim().replaceAll("[^a-zA-Z0-9_-]", "");
        return cleaned.isEmpty() ? "shot" : cleaned.substring(0, Math.min(20, cleaned.length()));
    }

    /**
     * 清洗绑定的 3D 模型资产列表并按 assetId 去重
     *
     * @param raw 原始绑定列表
     * @return 清洗后的列表
     */
    private static List<Studio3dProjectVO.BoundAssetItem> cleanBoundAssets(
            List<Studio3dProjectSaveRequest.BoundAssetItem> raw) {
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, Studio3dProjectVO.BoundAssetItem> dedup = new LinkedHashMap<>();
        for (Studio3dProjectSaveRequest.BoundAssetItem item : raw) {
            if (item == null || !StringUtils.hasText(item.getAssetId())) {
                continue;
            }
            Studio3dProjectVO.BoundAssetItem clean = new Studio3dProjectVO.BoundAssetItem();
            clean.setAssetId(item.getAssetId().trim());
            clean.setAssetName(StringUtils.hasText(item.getAssetName())
                    ? item.getAssetName().trim()
                    : clean.getAssetId());
            clean.setCategory(StringUtils.hasText(item.getCategory()) ? item.getCategory().trim() : "other");
            clean.setRoleNote(trimToNull(item.getRoleNote()));
            dedup.put(clean.getAssetId(), clean);
        }
        return new ArrayList<>(dedup.values());
    }

    /**
     * 反序列化绑定模型资产 JSON
     *
     * @param json JSON 文本
     * @return 绑定资产列表
     */
    private static List<Studio3dProjectVO.BoundAssetItem> readBoundAssets(String json) {
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>();
        }
        try {
            return JSON.readValue(json, BOUND_ASSET_LIST);
        } catch (JacksonException e) {
            log.warn("反序列化 3D 工程绑定资产 JSON 失败，返回空列表");
            return new ArrayList<>();
        }
    }

    /**
     * 反序列化渲染产物清单 JSON
     *
     * @param json JSON 文本
     * @return 产物清单列表
     */
    private static List<Studio3dRenderJobVO.OutputItem> readOutputItems(String json) {
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>();
        }
        try {
            return JSON.readValue(json, OUTPUT_ITEM_LIST);
        } catch (JacksonException e) {
            log.warn("反序列化 3D 渲染产物 JSON 失败，返回空列表");
            return new ArrayList<>();
        }
    }

    /**
     * 将对象序列化为 JSON 字符串
     *
     * @param value    待序列化对象
     * @param fallback 序列化失败时的回退文本
     * @return JSON 字符串
     */
    private static String writeJson(Object value, String fallback) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JacksonException e) {
            log.warn("3D 制片工坊 JSON 序列化失败，使用默认值", e);
            return fallback;
        }
    }

    /**
     * 去除字符串首尾空白，空串转 null
     *
     * @param raw 原始字符串
     * @return 清洗后的字符串或 null
     */
    private static String trimToNull(String raw) {
        return StringUtils.hasText(raw) ? raw.trim() : null;
    }

    /**
     * 忽略大小写子串匹配
     *
     * @param source 原字符串
     * @param needle 小写关键词
     * @return true 表示命中
     */
    private static boolean containsIgnoreCase(String source, String needle) {
        return StringUtils.hasText(source) && source.toLowerCase(Locale.ROOT).contains(needle);
    }

    /**
     * 提取文件小写扩展名（含点号）
     *
     * @param fileName 文件名
     * @return 扩展名或空串
     */
    private static String extractExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(dot).toLowerCase(Locale.ROOT);
    }

    /**
     * 关联作品校准结果记录
     * 1. 承载经归属校验后的作品 ID 与真实标题快照
     *
     * @param workId    关联作品 ID
     * @param workTitle 关联作品标题
     * @date: 2026-12-31 18:22:00
     * @author xiangqian
     */
    private record WorkRef(
            /**
             * 关联作品 ID
             */
            Long workId,
            /**
             * 关联作品标题
             */
            String workTitle
    ) {
    }
}
