package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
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
import com.nebula.scribe.service.ScribeVideoJobService;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.video.ComfyUiVideoProvider;
import com.nebula.scribe.video.ComfyUiWorkflowTemplateRegistry;
import com.nebula.scribe.video.ComfyUiWorkflowTemplateRegistry.WorkflowTemplateMeta;
import com.nebula.scribe.video.VideoCapability;
import com.nebula.scribe.video.VideoGenerationCommand;
import com.nebula.scribe.video.VideoGenerationProvider;
import com.nebula.scribe.video.VideoPollResult;
import com.nebula.scribe.video.VideoSubmitResult;
import com.nebula.scribe.video.WorkflowExportVideoProvider;
import com.nebula.scribe.vo.CastingGroupVO;
import com.nebula.scribe.vo.CastingImageVO;
import com.nebula.scribe.vo.ImageGenerateResultVO;
import com.nebula.scribe.vo.ScribeMediaUploadVO;
import com.nebula.scribe.vo.StoryboardEpisodeVO;
import com.nebula.scribe.vo.StoryboardShotVO;
import com.nebula.scribe.vo.VideoJobVO;
import com.nebula.scribe.vo.WorkStyleBibleVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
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
import java.util.concurrent.ThreadLocalRandom;

/**
 * 统一视频生成与首尾帧 / 3D Depth AI 重绘编排服务实现
 * 1. 实现 M2 单步一致尾帧 I2I 闭环：锁定分镜当前首帧 + 绑定角色定妆正脸生成尾帧并入库 {@code end_frame} 槽位
 * 2. 实现 M4 跨提供商异步视频任务队列：自动聚合分镜槽位与定妆正脸、编译 ComfyUI Workflow、提交轮询并归档 MinIO 回写分镜
 *
 * @date: 2026-12-31 20:10:00
 * @author xiangqian
 */
@Slf4j
@Service
public class ScribeVideoJobServiceImpl implements ScribeVideoJobService {

    /**
     * 允许筛选的任务状态集合
     */
    private static final Set<String> VALID_STATUSES = Set.of(
            "PENDING", "SUBMITTED", "RUNNING", "UPLOADING", "SUCCEEDED", "FAILED");

    /**
     * 尾帧 I2I 默认防穿帮负向护栏词
     */
    private static final String END_FRAME_NEG_GUARDRAIL =
            "scene change, face swap, different clothing, sudden camera jump, extra limbs, distorted face, watermark, text";

    /**
     * 视频与 Depth 重绘默认防漂移负向护栏词
     */
    private static final String VIDEO_NEG_GUARDRAIL =
            "blurry, distorted face, identity drift, flicker, jitter, warped anatomy, overspeed motion, watermark, text";

    /**
     * Jackson JSON 序列化器
     */
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * 任务快照 Map 反序列化类型
     */
    private static final TypeReference<Map<String, Object>> SNAPSHOT_MAP_TYPE = new TypeReference<>() {
    };

    /**
     * 异步视频任务持久化 Mapper
     */
    private final ScribeVideoJobMapper videoJobMapper;

    /**
     * 作品归属守卫（可为空，便于单测注入）
     */
    private final ScribeWorkGuard workGuard;

    /**
     * 分镜台查询服务
     */
    private final ScribeStoryboardService storyboardService;

    /**
     * 视觉定妆与画风圣经服务
     */
    private final ScribeCastingService castingService;

    /**
     * 站内 AI 生图 / I2I 服务
     */
    private final ScribeImageService imageService;

    /**
     * 媒体对象存储服务（MinIO / 自定义存储）
     */
    private final ScribeMediaStorageService mediaStorageService;

    /**
     * 分镜单镜抽卡版本回写服务
     */
    private final ScribeMcpPlotService plotService;

    /**
     * ComfyUI Workflow JSON 模板注册中心
     */
    private final ComfyUiWorkflowTemplateRegistry templateRegistry;

    /**
     * 已注册的视频生成提供商有序索引
     */
    private final Map<String, VideoGenerationProvider> providerMap;

    /**
     * 构造统一视频生成编排服务
     *
     * @param videoJobMapper      异步视频任务 Mapper
     * @param workGuard           作品归属守卫
     * @param storyboardService   分镜台服务
     * @param castingService      视觉定妆服务
     * @param imageService        站内 AI 生图服务
     * @param mediaStorageService 媒体对象存储服务
     * @param plotService         分镜 Take 回写服务
     * @param templateRegistry    ComfyUI 模板注册中心
     * @param providers           Spring 注入的视频提供商实现集合
     */
    @Autowired
    public ScribeVideoJobServiceImpl(
            ScribeVideoJobMapper videoJobMapper,
            @Autowired(required = false) ScribeWorkGuard workGuard,
            ScribeStoryboardService storyboardService,
            ScribeCastingService castingService,
            ScribeImageService imageService,
            ScribeMediaStorageService mediaStorageService,
            ScribeMcpPlotService plotService,
            ComfyUiWorkflowTemplateRegistry templateRegistry,
            List<VideoGenerationProvider> providers) {
        this.videoJobMapper = videoJobMapper;
        this.workGuard = workGuard;
        this.storyboardService = storyboardService;
        this.castingService = castingService;
        this.imageService = imageService;
        this.mediaStorageService = mediaStorageService;
        this.plotService = plotService;
        this.templateRegistry = templateRegistry;
        Map<String, VideoGenerationProvider> map = new LinkedHashMap<>();
        if (providers != null) {
            for (VideoGenerationProvider p : providers) {
                if (p != null && StringUtils.hasText(p.providerCode())) {
                    map.put(p.providerCode().trim(), p);
                }
            }
        }
        this.providerMap = Collections.unmodifiableMap(map);
    }

    /**
     * 查询已注册的视频生成提供商与标准化 ComfyUI 工作流模板清单
     *
     * @return 能力元数据映射
     */
    @Override
    public Map<String, Object> capabilities() {
        List<Map<String, Object>> providerItems = new ArrayList<>();
        for (VideoGenerationProvider p : providerMap.values()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("code", p.providerCode());
            item.put("displayName", p.displayName());
            item.put("available", p.isAvailable(null));
            item.put("capabilities", p.capabilities().stream()
                    .map(VideoCapability::name)
                    .toList());
            providerItems.add(item);
        }

        List<Map<String, Object>> workflowItems = new ArrayList<>();
        for (WorkflowTemplateMeta meta : templateRegistry.listTemplates()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("code", meta.code());
            item.put("label", meta.label());
            item.put("mode", meta.mode());
            item.put("outputMediaKind", meta.outputMediaKind());
            item.put("requiredInputs", meta.requiredInputs());
            item.put("description", meta.description());
            workflowItems.add(item);
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("providers", providerItems);
        res.put("workflows", workflowItems);
        return res;
    }

    /**
     * 基于当前分镜镜头选定首帧 + 绑定角色定妆正脸执行单步 I2I 编辑，生成一致尾帧并写入 {@code end_frame} 槽位
     *
     * @param workId    作品 ID
     * @param episodeId 分镜集 ID
     * @param shotId    分镜镜头 ID
     * @param req       单步变化描述与参数请求体
     * @return 包含更新后镜头、尾帧直链、Take ID 与耗时的结果映射
     */
    @Override
    public Map<String, Object> generateShotEndFrame(Long workId,
                                                    Long episodeId,
                                                    Long shotId,
                                                    ShotEndFrameGenerateRequest req) {
        Long userId = requireUserId();
        requireWorkAccess(workId);
        long startMs = System.currentTimeMillis();

        StoryboardEpisodeVO episode = storyboardService.getEpisode(workId, episodeId);
        StoryboardShotVO shot = findShotOrThrow(episode, shotId);

        String sourceKeyframeUrl = StringUtils.hasText(req.getSourceKeyframeUrl())
                ? req.getSourceKeyframeUrl().trim()
                : resolveTakeImageUrl(shot, "keyframe", true);
        if (!StringUtils.hasText(sourceKeyframeUrl)) {
            throw new BizException(HttpStatus.BAD_REQUEST,
                    "当前镜头尚未选定首帧图片，请先生成或上传首帧（keyframe）后再基于首帧生成一致尾帧");
        }

        boolean attachCasting = req.getAttachCastingRefs() == null || Boolean.TRUE.equals(req.getAttachCastingRefs());
        List<String> castingFaces = attachCasting ? resolveCastingFaceUrls(workId, shot) : List.of();

        // 组装 I2I 参考图：图 1 必为首帧锚点，最多再附带 2 张角色定妆正脸（受 ScribeImageService 3 张上限约束）
        List<String> refs = new ArrayList<>(3);
        refs.add(sourceKeyframeUrl);
        int attachedCastingCount = 0;
        for (String faceUrl : castingFaces) {
            if (refs.size() >= 3) {
                break;
            }
            if (!Objects.equals(faceUrl, sourceKeyframeUrl)) {
                refs.add(faceUrl);
                attachedCastingCount++;
            }
        }

        WorkStyleBibleVO styleBible = fetchStyleBibleQuietly(workId);
        String aspectRatio = StringUtils.hasText(req.getAspectRatio())
                ? req.getAspectRatio().trim()
                : (StringUtils.hasText(episode.getAspectRatio()) ? episode.getAspectRatio().trim() : "9:16");

        StringBuilder promptBuilder = new StringBuilder();
        promptBuilder.append("以参考图 1（镜头首帧）为严格基准，保持场景空间布局、机位构图、光线色调、人物面部特征与服化道 100% 一致，")
                .append("禁止切换机位或重绘背景，仅执行以下单步动作/位置推进作为本镜头终点尾帧：")
                .append(req.getDeltaPrompt().trim());
        if (shot.getVideoConfig() != null && StringUtils.hasText(shot.getVideoConfig().getStabilityAnchor())) {
            promptBuilder.append("。空间与身份锚点：").append(shot.getVideoConfig().getStabilityAnchor().trim());
        }

        String negativePrompt = mergeNegativePrompts(
                styleBible != null ? styleBible.getNegativePrompt() : null,
                END_FRAME_NEG_GUARDRAIL);

        ImageGenerateRequest imgReq = new ImageGenerateRequest();
        imgReq.setPrompt(promptBuilder.toString());
        imgReq.setNegativePrompt(negativePrompt);
        imgReq.setAspectRatio(aspectRatio);
        imgReq.setReferenceImages(refs);

        ImageGenerateResultVO genResult = imageService.generate(imgReq);
        if (genResult == null || !StringUtils.hasText(genResult.getUrl())) {
            throw new BizException("站内生图服务未返回有效尾帧图片");
        }

        String finalUrl = persistImageIfEnabled(
                genResult.getUrl(), genResult.getMimeType(), userId, workId, shotId);

        String takeId = "tk_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        ShotTakeDTO take = new ShotTakeDTO();
        take.setId(takeId);
        take.setKind("end_frame");
        take.setLabel("一致尾帧 · I2I");
        take.setImageUrl(finalUrl);
        take.setModel(StringUtils.hasText(genResult.getModel())
                ? genResult.getModel()
                : ("I2I · " + (StringUtils.hasText(genResult.getProvider()) ? genResult.getProvider() : "internal")));
        take.setNote(StringUtils.hasText(req.getNote())
                ? req.getNote().trim()
                : ("单步推进：" + truncate(req.getDeltaPrompt().trim(), 120)));

        boolean selectTake = req.getSelect() == null || Boolean.TRUE.equals(req.getSelect());
        StoryboardShotVO updatedShot = plotService.appendShotTake(
                workId, episodeId, shotId, take, selectTake, null);
        long costMs = System.currentTimeMillis() - startMs;

        log.info("单步一致尾帧生成并回写分镜成功, workId={}, episodeId={}, shotId={}, takeId={}, castingRefs={}, costMs={}",
                workId, episodeId, shotId, takeId, attachedCastingCount, costMs);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("shot", updatedShot);
        result.put("imageUrl", finalUrl);
        result.put("takeId", takeId);
        result.put("sourceKeyframeUrl", sourceKeyframeUrl);
        result.put("castingRefCount", attachedCastingCount);
        result.put("mode", genResult.getMode());
        result.put("costMs", costMs);
        return result;
    }

    /**
     * 提交一条异步视频生成或 3D Depth AI 重绘任务（自动聚合分镜槽位与角色定妆正脸）
     *
     * @param req 提交请求体
     * @return 新建后的视频任务视图（含编译后 ComfyUI Workflow JSON）
     */
    @Override
    public VideoJobVO submitJob(VideoJobSubmitRequest req) {
        Long userId = requireUserId();
        requireWorkAccess(req.getWorkId());

        StoryboardEpisodeVO episode = storyboardService.getEpisode(req.getWorkId(), req.getEpisodeId());
        StoryboardShotVO shot = findShotOrThrow(episode, req.getShotId());

        // 1. 解析工作流模板与生成模式
        String workflowCode = resolveWorkflowCode(req, shot);
        WorkflowTemplateMeta templateMeta = templateRegistry.requireTemplate(workflowCode);
        String mode = StringUtils.hasText(req.getMode()) ? req.getMode().trim() : templateMeta.mode();

        // 2. 解析视频提供商（未指定时优先 ComfyUI，未配置 ComfyUI 地址时优雅降级至 workflow_export）
        VideoGenerationProvider provider = resolveProvider(req.getProviderCode(), req.getProviderBaseUrl());

        // 3. 自动聚合分镜多槽位资产与角色定妆正脸
        String startFrameUrl = firstNonBlank(req.getStartFrameUrl(), resolveTakeImageUrl(shot, "keyframe", true));
        String endFrameUrl = firstNonBlank(req.getEndFrameUrl(), resolveTakeImageUrl(shot, "end_frame", false));
        String depthVideoUrl = firstNonBlank(req.getDepthVideoUrl(), resolveTakeVideoUrl(shot, "depth_video"));
        String depthFrame0Url = firstNonBlank(req.getDepthFrame0Url(), resolveTakeImageUrl(shot, "depth_frame0", false));

        boolean attachCasting = resolveAttachCastingFlag(req.getAttachCastingRefs(), shot.getVideoConfig());
        List<String> castingFaceUrls = attachCasting ? resolveCastingFaceUrls(req.getWorkId(), shot) : List.of();

        validateRequiredAssets(workflowCode, startFrameUrl, endFrameUrl, depthVideoUrl, depthFrame0Url);

        // 4. 组装提示词、防漂移负向词、16 对齐分辨率与 Wan 4k+1 帧数
        WorkStyleBibleVO styleBible = fetchStyleBibleQuietly(req.getWorkId());
        String positivePrompt = resolvePositivePrompt(req.getPrompt(), workflowCode, shot);
        String negativePrompt = mergeNegativePrompts(
                firstNonBlank(req.getNegativePrompt(), styleBible != null ? styleBible.getNegativePrompt() : null),
                VIDEO_NEG_GUARDRAIL);

        String aspectRatio = StringUtils.hasText(episode.getAspectRatio()) ? episode.getAspectRatio().trim() : "9:16";
        int[] dims = resolveDimensions(aspectRatio, "image".equals(templateMeta.outputMediaKind()));
        int width = dims[0];
        int height = dims[1];
        int fps = req.getFps() != null ? req.getFps() : 16;
        int durationSec = req.getDurationSec() != null
                ? req.getDurationSec()
                : (shot.getDurationSec() != null && shot.getDurationSec() > 0
                ? Math.min(30, shot.getDurationSec()) : 5);
        int numFrames = alignWanFrameCount(fps, durationSec);
        int steps = req.getSteps() != null ? req.getSteps() : 24;
        double cfg = req.getCfg() != null ? req.getCfg() : 6.0;
        double motionStrength = resolveDouble(
                req.getMotionStrength(),
                shot.getVideoConfig() != null ? shot.getVideoConfig().getMotionStrength() : null,
                0.35);
        double imageFidelity = resolveDouble(
                req.getImageFidelity(),
                shot.getVideoConfig() != null ? shot.getVideoConfig().getImageFidelity() : null,
                0.85);
        long seed = req.getSeed() != null
                ? req.getSeed()
                : ThreadLocalRandom.current().nextLong(100_000L, 999_999_999L);

        // 5. 构建不含密钥的安全快照并先落库获取稳定主键 ID
        Map<String, Object> snapshot = buildSafeSnapshot(
                workflowCode, mode, positivePrompt, negativePrompt,
                startFrameUrl, endFrameUrl, depthVideoUrl, depthFrame0Url, castingFaceUrls,
                width, height, fps, durationSec, numFrames, steps, cfg, motionStrength, imageFidelity, seed,
                req.getProviderBaseUrl());

        ScribeVideoJob job = new ScribeVideoJob();
        job.setUserId(userId);
        job.setWorkId(req.getWorkId());
        job.setEpisodeId(req.getEpisodeId());
        job.setShotId(req.getShotId());
        job.setStudio3dJobId(req.getStudio3dJobId());
        job.setProviderCode(provider.providerCode());
        job.setWorkflowCode(workflowCode);
        job.setMode(mode);
        job.setRequestSnapshotJson(writeJson(snapshot, "{}"));
        job.setStatus("PENDING");
        job.setProgress(5);
        videoJobMapper.insert(job);

        // 6. 使用真实 jobId 编译可执行 ComfyUI Workflow JSON
        String compiledWorkflow = compileWorkflow(
                workflowCode, job.getId(), positivePrompt, negativePrompt,
                startFrameUrl, endFrameUrl, depthVideoUrl, depthFrame0Url, castingFaceUrls,
                width, height, fps, numFrames, steps, cfg, motionStrength, imageFidelity, seed);

        VideoGenerationCommand cmd = new VideoGenerationCommand(
                job.getId(),
                userId,
                req.getWorkId(),
                mode,
                workflowCode,
                positivePrompt,
                negativePrompt,
                startFrameUrl,
                endFrameUrl,
                depthVideoUrl,
                depthFrame0Url,
                castingFaceUrls,
                width,
                height,
                fps,
                durationSec,
                steps,
                cfg,
                motionStrength,
                imageFidelity,
                seed,
                trimToNull(req.getProviderBaseUrl()),
                trimToNull(req.getProviderApiKey()),
                compiledWorkflow
        );

        try {
            VideoSubmitResult submitResult = provider.submit(cmd);
            String finalWorkflow = StringUtils.hasText(submitResult.resolvedWorkflowJson())
                    ? submitResult.resolvedWorkflowJson()
                    : compiledWorkflow;
            String nextStatus = StringUtils.hasText(submitResult.initialStatus())
                    ? submitResult.initialStatus()
                    : "SUBMITTED";
            int nextProgress = Math.max(5, Math.min(99, submitResult.initialProgress()));

            videoJobMapper.update(new ScribeVideoJob(), new LambdaUpdateWrapper<ScribeVideoJob>()
                    .eq(ScribeVideoJob::getId, job.getId())
                    .set(ScribeVideoJob::getExternalTaskId, submitResult.externalTaskId())
                    .set(ScribeVideoJob::getStatus, nextStatus)
                    .set(ScribeVideoJob::getProgress, nextProgress)
                    .set(ScribeVideoJob::getCompiledWorkflowJson, finalWorkflow)
                    .set(ScribeVideoJob::getErrorMessage, null)
                    .set(ScribeVideoJob::getUpdateTime, LocalDateTime.now()));

            log.info("异步视频/Depth 重绘任务已提交, jobId={}, workId={}, shotId={}, provider={}, workflow={}, status={}, castingRefs={}",
                    job.getId(), req.getWorkId(), req.getShotId(), provider.providerCode(),
                    workflowCode, nextStatus, castingFaceUrls.size());
        } catch (Exception e) {
            String err = truncate(e.getMessage(), 480);
            videoJobMapper.update(new ScribeVideoJob(), new LambdaUpdateWrapper<ScribeVideoJob>()
                    .eq(ScribeVideoJob::getId, job.getId())
                    .set(ScribeVideoJob::getStatus, "FAILED")
                    .set(ScribeVideoJob::getProgress, 0)
                    .set(ScribeVideoJob::getCompiledWorkflowJson, compiledWorkflow)
                    .set(ScribeVideoJob::getErrorMessage, err)
                    .set(ScribeVideoJob::getUpdateTime, LocalDateTime.now()));
            log.warn("异步视频任务提交外部提供商失败, jobId={}, provider={}, err={}",
                    job.getId(), provider.providerCode(), err);
            if (e instanceof BizException biz) {
                throw biz;
            }
            throw new BizException("提交视频生成任务失败：" + err);
        }

        return toVO(videoJobMapper.selectById(job.getId()));
    }

    /**
     * 查询当前作者名下的视频生成任务列表
     *
     * @param workId    可选作品 ID 筛选
     * @param episodeId 可选分镜集 ID 筛选
     * @param shotId    可选分镜镜头 ID 筛选
     * @param status    可选状态筛选
     * @return 按创建时间倒序排列的任务列表
     */
    @Override
    public List<VideoJobVO> listJobs(Long workId, Long episodeId, Long shotId, String status) {
        Long userId = requireUserId();
        boolean admin = isAdmin(userId);
        String cleanStatus = StringUtils.hasText(status) ? status.trim().toUpperCase(Locale.ROOT) : null;
        if (cleanStatus != null && !"ALL".equals(cleanStatus) && !VALID_STATUSES.contains(cleanStatus)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "不支持的任务状态筛选：" + status);
        }

        List<ScribeVideoJob> jobs = videoJobMapper.selectList(
                new LambdaQueryWrapper<ScribeVideoJob>()
                        .eq(!admin, ScribeVideoJob::getUserId, userId)
                        .eq(workId != null, ScribeVideoJob::getWorkId, workId)
                        .eq(episodeId != null, ScribeVideoJob::getEpisodeId, episodeId)
                        .eq(shotId != null, ScribeVideoJob::getShotId, shotId)
                        .eq(cleanStatus != null && !"ALL".equals(cleanStatus), ScribeVideoJob::getStatus, cleanStatus)
                        .orderByDesc(ScribeVideoJob::getCreateTime, ScribeVideoJob::getId));

        return jobs.stream().map(this::toVO).toList();
    }

    /**
     * 查询单个视频生成任务详情（含完整编译后 Workflow JSON）
     *
     * @param jobId 任务主键 ID
     * @return 任务详情视图
     */
    @Override
    public VideoJobVO getJob(Long jobId) {
        return toVO(requireOwnedJob(jobId));
    }

    /**
     * 主动轮询外部视频提供商任务状态；若上游已完成则自动转存至 MinIO 并回写分镜抽卡池
     *
     * @param jobId           任务主键 ID
     * @param overrideBaseUrl 可选覆写服务地址
     * @param overrideApiKey  可选覆写密钥
     * @return 最新任务视图
     */
    @Override
    public VideoJobVO pollJob(Long jobId, String overrideBaseUrl, String overrideApiKey) {
        ScribeVideoJob job = requireOwnedJob(jobId);
        if ("SUCCEEDED".equals(job.getStatus())) {
            return toVO(job);
        }

        VideoGenerationProvider provider = providerMap.get(job.getProviderCode());
        if (provider == null || WorkflowExportVideoProvider.CODE.equals(job.getProviderCode())) {
            return toVO(job);
        }

        Map<String, Object> snapshot = readSnapshot(job.getRequestSnapshotJson());
        String savedBaseUrl = snapshot.get("providerBaseUrl") instanceof String s ? s : null;
        String effectiveBaseUrl = firstNonBlank(overrideBaseUrl, savedBaseUrl);

        VideoPollResult poll = provider.poll(job.getExternalTaskId(), effectiveBaseUrl, overrideApiKey);
        if (poll == null) {
            return toVO(job);
        }

        if ("FAILED".equals(poll.status())) {
            long costMs = calcElapsedMs(job.getCreateTime());
            videoJobMapper.update(new ScribeVideoJob(), new LambdaUpdateWrapper<ScribeVideoJob>()
                    .eq(ScribeVideoJob::getId, job.getId())
                    .set(ScribeVideoJob::getStatus, "FAILED")
                    .set(ScribeVideoJob::getProgress, 0)
                    .set(ScribeVideoJob::getErrorMessage, truncate(poll.errorMessage(), 480))
                    .set(ScribeVideoJob::getCostMs, costMs)
                    .set(ScribeVideoJob::getUpdateTime, LocalDateTime.now()));
            log.warn("异步视频任务上游执行失败, jobId={}, provider={}, err={}",
                    job.getId(), job.getProviderCode(), poll.errorMessage());
            return toVO(videoJobMapper.selectById(job.getId()));
        }

        if ("SUCCEEDED".equals(poll.status()) && StringUtils.hasText(poll.outputUrl())) {
            videoJobMapper.update(new ScribeVideoJob(), new LambdaUpdateWrapper<ScribeVideoJob>()
                    .eq(ScribeVideoJob::getId, job.getId())
                    .set(ScribeVideoJob::getStatus, "UPLOADING")
                    .set(ScribeVideoJob::getProgress, 92)
                    .set(ScribeVideoJob::getUpdateTime, LocalDateTime.now()));

            boolean isImageOutput = ComfyUiWorkflowTemplateRegistry.WF_DEPTH_KEYFRAME.equals(job.getWorkflowCode())
                    || "image".equalsIgnoreCase(poll.outputMediaKind());
            String expectedKind = isImageOutput ? "image" : "video";
            String takeKind = isImageOutput ? "keyframe" : "video";

            String permanentUrl = poll.outputUrl().trim();
            if (mediaStorageService != null && mediaStorageService.isObjectStorageEnabled()) {
                ScribeMediaUploadVO archived = mediaStorageService.persistRemoteUrl(
                        permanentUrl, expectedKind, job.getUserId(), job.getWorkId(), "studio3d");
                permanentUrl = archived.getUrl();
            }

            String takeId = appendResultTakeToShot(job, takeKind, permanentUrl, null);
            long costMs = calcElapsedMs(job.getCreateTime());

            videoJobMapper.update(new ScribeVideoJob(), new LambdaUpdateWrapper<ScribeVideoJob>()
                    .eq(ScribeVideoJob::getId, job.getId())
                    .set(ScribeVideoJob::getStatus, "SUCCEEDED")
                    .set(ScribeVideoJob::getProgress, 100)
                    .set(ScribeVideoJob::getResultUrl, permanentUrl)
                    .set(ScribeVideoJob::getResultTakeId, takeId)
                    .set(ScribeVideoJob::getErrorMessage, null)
                    .set(ScribeVideoJob::getCostMs, costMs)
                    .set(ScribeVideoJob::getUpdateTime, LocalDateTime.now()));

            log.info("异步视频任务已完成并归档回写分镜, jobId={}, shotId={}, takeKind={}, takeId={}, costMs={}",
                    job.getId(), job.getShotId(), takeKind, takeId, costMs);
            return toVO(videoJobMapper.selectById(job.getId()));
        }

        String nextStatus = StringUtils.hasText(poll.status()) ? poll.status() : "RUNNING";
        int nextProgress = Math.max(job.getProgress() != null ? job.getProgress() : 10,
                Math.min(90, poll.progress()));
        videoJobMapper.update(new ScribeVideoJob(), new LambdaUpdateWrapper<ScribeVideoJob>()
                .eq(ScribeVideoJob::getId, job.getId())
                .set(ScribeVideoJob::getStatus, nextStatus)
                .set(ScribeVideoJob::getProgress, nextProgress)
                .set(ScribeVideoJob::getUpdateTime, LocalDateTime.now()));
        return toVO(videoJobMapper.selectById(job.getId()));
    }

    /**
     * 手动或脚本上传已完成渲染的视频/首帧文件，自动归档 MinIO、回写分镜并标记任务成功
     *
     * @param jobId 任务主键 ID
     * @param file  成片 MP4/WebM/MOV 或首帧 PNG/JPEG/WebP
     * @param note  可选备注
     * @return 更新后的任务视图
     */
    @Override
    public VideoJobVO completeJobWithUpload(Long jobId, MultipartFile file, String note) {
        ScribeVideoJob job = requireOwnedJob(jobId);
        if (file == null || file.isEmpty()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请选择要回传的成片视频或图片文件");
        }

        ScribeMediaUploadVO uploaded = mediaStorageService.uploadMultipart(
                file, job.getUserId(), job.getWorkId(), "studio3d");
        boolean expectsImage = ComfyUiWorkflowTemplateRegistry.WF_DEPTH_KEYFRAME.equals(job.getWorkflowCode());
        if (expectsImage && !"image".equals(uploaded.getMediaKind())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "深度首帧任务需上传 PNG/JPEG/WebP 图片文件");
        }
        if (!expectsImage && !"video".equals(uploaded.getMediaKind())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "视频生成任务需上传 MP4/WebM/MOV 视频文件");
        }

        String takeKind = expectsImage ? "keyframe" : "video";
        String takeId = appendResultTakeToShot(job, takeKind, uploaded.getUrl(), note);
        long costMs = calcElapsedMs(job.getCreateTime());

        videoJobMapper.update(new ScribeVideoJob(), new LambdaUpdateWrapper<ScribeVideoJob>()
                .eq(ScribeVideoJob::getId, job.getId())
                .set(ScribeVideoJob::getStatus, "SUCCEEDED")
                .set(ScribeVideoJob::getProgress, 100)
                .set(ScribeVideoJob::getResultUrl, uploaded.getUrl())
                .set(ScribeVideoJob::getResultTakeId, takeId)
                .set(ScribeVideoJob::getErrorMessage, null)
                .set(ScribeVideoJob::getCostMs, costMs)
                .set(ScribeVideoJob::getUpdateTime, LocalDateTime.now()));

        log.info("手工回传视频任务产物并归档分镜成功, jobId={}, shotId={}, takeKind={}, takeId={}, bytes={}",
                job.getId(), job.getShotId(), takeKind, takeId, uploaded.getSizeBytes());
        return toVO(videoJobMapper.selectById(job.getId()));
    }

    /**
     * 逻辑删除一条视频生成任务记录
     *
     * @param jobId 任务主键 ID
     */
    @Override
    public void deleteJob(Long jobId) {
        ScribeVideoJob job = requireOwnedJob(jobId);
        videoJobMapper.deleteById(job.getId());
        log.info("异步视频任务已删除, jobId={}, shotId={}", job.getId(), job.getShotId());
    }

    // =========================================================================
    // 内部编排与资产聚合辅助方法
    // =========================================================================

    /**
     * 将最终生成的视频或首帧产物追加到目标分镜抽卡池（Takes）并默认选中入片
     *
     * @param job          任务实体
     * @param takeKind     槽位类型：video / keyframe
     * @param permanentUrl 永久访问直链
     * @param customNote   可选备注
     * @return 生成的 Take ID
     */
    private String appendResultTakeToShot(ScribeVideoJob job,
                                          String takeKind,
                                          String permanentUrl,
                                          String customNote) {
        String takeId = "tk_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        Map<String, Object> snapshot = readSnapshot(job.getRequestSnapshotJson());
        String startFrameUrl = snapshot.get("startFrameUrl") instanceof String s ? s : null;
        Object seedObj = snapshot.get("seed");

        ShotTakeDTO take = new ShotTakeDTO();
        take.setId(takeId);
        take.setKind(takeKind);
        take.setLabel(buildResultTakeLabel(job.getWorkflowCode(), takeKind));
        take.setModel(job.getProviderCode() + " · " + job.getWorkflowCode());
        take.setSeed(seedObj != null ? String.valueOf(seedObj) : null);
        take.setNote(StringUtils.hasText(customNote)
                ? customNote.trim()
                : ("任务 #" + job.getId() + " 自动归档回写（" + job.getWorkflowCode() + "）"));

        if ("keyframe".equals(takeKind)) {
            take.setImageUrl(permanentUrl);
        } else {
            take.setVideoUrl(permanentUrl);
            if (StringUtils.hasText(startFrameUrl)) {
                take.setImageUrl(startFrameUrl);
            }
        }

        plotService.appendShotTake(job.getWorkId(), job.getEpisodeId(), job.getShotId(), take, true, null);
        return takeId;
    }

    /**
     * 按分镜已绑定角色定妆组自动提取正脸 / 主参考图 URL 列表（去重保序）
     *
     * @param workId 作品 ID
     * @param shot   分镜镜头视图
     * @return 角色定妆正脸参考图 URL 列表
     */
    private List<String> resolveCastingFaceUrls(Long workId, StoryboardShotVO shot) {
        if (castingService == null
                || shot.getCharacterBindings() == null
                || shot.getCharacterBindings().isEmpty()) {
            return List.of();
        }
        List<CastingGroupVO> groups;
        try {
            groups = castingService.listGroups(workId, null);
        } catch (Exception e) {
            log.warn("读取作品定妆组失败，跳过自动正脸聚合, workId={}, err={}", workId, e.getMessage());
            return List.of();
        }
        if (groups == null || groups.isEmpty()) {
            return List.of();
        }

        Map<String, CastingGroupVO> groupById = new LinkedHashMap<>();
        Map<Long, List<CastingGroupVO>> groupsByChar = new LinkedHashMap<>();
        for (CastingGroupVO g : groups) {
            if (StringUtils.hasText(g.getId())) {
                groupById.put(g.getId(), g);
            }
            if (g.getCharacterId() != null) {
                groupsByChar.computeIfAbsent(g.getCharacterId(), k -> new ArrayList<>()).add(g);
            }
        }

        Set<String> urls = new LinkedHashSet<>();
        for (ShotCharacterBindingDTO binding : shot.getCharacterBindings()) {
            if (binding == null) {
                continue;
            }
            CastingGroupVO matched = null;
            if (StringUtils.hasText(binding.getGroupId())) {
                matched = groupById.get(binding.getGroupId().trim());
            }
            if (matched == null && binding.getCharacterId() != null) {
                List<CastingGroupVO> candidates = groupsByChar.get(binding.getCharacterId());
                if (candidates != null && !candidates.isEmpty()) {
                    matched = candidates.stream()
                            .filter(g -> Boolean.TRUE.equals(g.getIsDefault()))
                            .findFirst()
                            .orElse(candidates.getFirst());
                }
            }
            String bestFace = pickBestFaceImageUrl(matched);
            if (StringUtils.hasText(bestFace)) {
                urls.add(bestFace);
            }
        }
        return new ArrayList<>(urls);
    }

    /**
     * 在定妆图集组内按优先级挑选最适合锁脸的正脸参考图（front_closeup / front > isPrimary > 首张）
     *
     * @param group 定妆图集组
     * @return 图片直链或 null
     */
    private static String pickBestFaceImageUrl(CastingGroupVO group) {
        if (group == null || group.getImages() == null || group.getImages().isEmpty()) {
            return null;
        }
        List<CastingImageVO> images = group.getImages().stream()
                .filter(img -> img != null && StringUtils.hasText(img.getUrl()))
                .toList();
        if (images.isEmpty()) {
            return null;
        }
        for (String preferredRole : new String[]{"front_closeup", "front", "portrait", "face"}) {
            for (CastingImageVO img : images) {
                if (preferredRole.equalsIgnoreCase(img.getRole())) {
                    return img.getUrl().trim();
                }
            }
        }
        return images.stream()
                .filter(img -> Boolean.TRUE.equals(img.getIsPrimary()))
                .map(CastingImageVO::getUrl)
                .findFirst()
                .orElse(images.getFirst().getUrl())
                .trim();
    }

    /**
     * 根据请求参数、镜头配置及现有槽位智能推导工作流模板编码
     *
     * @param req  提交请求体
     * @param shot 目标镜头视图
     * @return 工作流模板编码
     */
    private String resolveWorkflowCode(VideoJobSubmitRequest req, StoryboardShotVO shot) {
        if (StringUtils.hasText(req.getWorkflowCode())) {
            return templateRegistry.requireTemplate(req.getWorkflowCode()).code();
        }
        if (StringUtils.hasText(req.getMode())) {
            return templateRegistry.resolveWorkflowCodeByMode(req.getMode());
        }
        if (shot.getVideoConfig() != null && StringUtils.hasText(shot.getVideoConfig().getMode())) {
            return templateRegistry.resolveWorkflowCodeByMode(shot.getVideoConfig().getMode());
        }
        if (StringUtils.hasText(req.getDepthVideoUrl()) || StringUtils.hasText(resolveTakeVideoUrl(shot, "depth_video"))) {
            return ComfyUiWorkflowTemplateRegistry.WF_V2V_DEPTH_REF;
        }
        if (StringUtils.hasText(req.getEndFrameUrl()) || StringUtils.hasText(resolveTakeImageUrl(shot, "end_frame", false))) {
            return ComfyUiWorkflowTemplateRegistry.WF_I2V_FIRST_LAST;
        }
        if (StringUtils.hasText(req.getDepthFrame0Url()) || StringUtils.hasText(resolveTakeImageUrl(shot, "depth_frame0", false))) {
            return ComfyUiWorkflowTemplateRegistry.WF_DEPTH_KEYFRAME;
        }
        return ComfyUiWorkflowTemplateRegistry.WF_I2V_FIRST_LAST;
    }

    /**
     * 解析目标视频提供商（支持自动降级到离线 Workflow 导出）
     *
     * @param requestedCode   显式指定的提供商编码
     * @param overrideBaseUrl 可选覆写服务地址
     * @return 可用提供商实例
     */
    private VideoGenerationProvider resolveProvider(String requestedCode, String overrideBaseUrl) {
        if (StringUtils.hasText(requestedCode)) {
            VideoGenerationProvider chosen = providerMap.get(requestedCode.trim());
            if (chosen == null) {
                throw new BizException(HttpStatus.BAD_REQUEST, "不支持的视频生成提供商：" + requestedCode);
            }
            if (!chosen.isAvailable(overrideBaseUrl)) {
                throw new BizException(HttpStatus.BAD_REQUEST,
                        "提供商「" + chosen.displayName() + "」尚未配置服务地址，请填写 ComfyUI Base URL 或改用「导出 ComfyUI Workflow」模式");
            }
            return chosen;
        }
        VideoGenerationProvider comfy = providerMap.get(ComfyUiVideoProvider.CODE);
        if (comfy != null && comfy.isAvailable(overrideBaseUrl)) {
            return comfy;
        }
        VideoGenerationProvider exporter = providerMap.get(WorkflowExportVideoProvider.CODE);
        if (exporter != null) {
            return exporter;
        }
        throw new BizException("服务端未注册任何可用的视频生成提供商");
    }

    /**
     * 按模板硬性依赖校验所需槽位资产是否齐全，缺失时返回可执行指引
     *
     * @param workflowCode   模板编码
     * @param startFrameUrl  首帧 URL
     * @param endFrameUrl    尾帧 URL
     * @param depthVideoUrl  3D 深度视频 URL
     * @param depthFrame0Url 3D 首帧深度图 URL
     */
    private static void validateRequiredAssets(String workflowCode,
                                               String startFrameUrl,
                                               String endFrameUrl,
                                               String depthVideoUrl,
                                               String depthFrame0Url) {
        if (ComfyUiWorkflowTemplateRegistry.WF_V2V_DEPTH_REF.equals(workflowCode)) {
            if (!StringUtils.hasText(depthVideoUrl)) {
                throw new BizException(HttpStatus.BAD_REQUEST,
                        "3D Depth 重绘模板（wf_v2v_depth_ref）需要本镜已入库的 Depth 深度视频（depth_video），请先在 3D 制片工坊渲染并回写分镜");
            }
            if (!StringUtils.hasText(startFrameUrl)) {
                throw new BizException(HttpStatus.BAD_REQUEST,
                        "3D Depth 重绘模板需要本镜选定首帧（keyframe），请先生成首帧或使用「3D 首帧深度图对齐生成首帧」模板");
            }
        } else if (ComfyUiWorkflowTemplateRegistry.WF_I2V_FIRST_LAST.equals(workflowCode)) {
            if (!StringUtils.hasText(startFrameUrl)) {
                throw new BizException(HttpStatus.BAD_REQUEST,
                        "首尾帧控速模板（wf_i2v_first_last）需要本镜选定首帧（keyframe）");
            }
            if (!StringUtils.hasText(endFrameUrl)) {
                throw new BizException(HttpStatus.BAD_REQUEST,
                        "首尾帧控速模板（wf_i2v_first_last）需要本镜一致尾帧（end_frame），请先点击「基于首帧生成一致尾帧」一键生成");
            }
        } else if (ComfyUiWorkflowTemplateRegistry.WF_DEPTH_KEYFRAME.equals(workflowCode)) {
            if (!StringUtils.hasText(depthFrame0Url)) {
                throw new BizException(HttpStatus.BAD_REQUEST,
                        "3D 首帧深度图对齐模板（wf_depth_keyframe）需要本镜已入库的首帧深度图（depth_frame0），请先在 3D 制片工坊导出并回写分镜");
            }
        }
    }

    /**
     * 注入全部字符串与数值占位符并编译合法 ComfyUI Workflow JSON
     *
     * @param workflowCode    模板编码
     * @param jobId           平台任务 ID
     * @param positivePrompt  正向提示词
     * @param negativePrompt  负向提示词
     * @param startFrameUrl   首帧地址
     * @param endFrameUrl     尾帧地址
     * @param depthVideoUrl   深度视频地址
     * @param depthFrame0Url  首帧深度图地址
     * @param castingFaceUrls 定妆正脸地址列表
     * @param width           宽
     * @param height          高
     * @param fps             帧率
     * @param numFrames       总帧数（4k+1）
     * @param steps           采样步数
     * @param cfg             CFG 系数
     * @param motionStrength  运动幅度
     * @param imageFidelity   忠实度
     * @param seed            随机种子
     * @return 编译后的合法 JSON 字符串
     */
    private String compileWorkflow(String workflowCode,
                                   Long jobId,
                                   String positivePrompt,
                                   String negativePrompt,
                                   String startFrameUrl,
                                   String endFrameUrl,
                                   String depthVideoUrl,
                                   String depthFrame0Url,
                                   List<String> castingFaceUrls,
                                   int width,
                                   int height,
                                   int fps,
                                   int numFrames,
                                   int steps,
                                   double cfg,
                                   double motionStrength,
                                   double imageFidelity,
                                   long seed) {
        String primaryFace = (castingFaceUrls != null && !castingFaceUrls.isEmpty())
                ? castingFaceUrls.getFirst()
                : safeString(startFrameUrl);

        Map<String, String> stringVars = new LinkedHashMap<>();
        stringVars.put("JOB_ID", String.valueOf(jobId));
        stringVars.put("POSITIVE_PROMPT", positivePrompt);
        stringVars.put("VIDEO_PROMPT", positivePrompt);
        stringVars.put("NEGATIVE_PROMPT", negativePrompt);
        stringVars.put("START_FRAME_IMAGE", safeString(startFrameUrl));
        stringVars.put("END_FRAME_IMAGE", safeString(endFrameUrl));
        stringVars.put("DEPTH_VIDEO_FILE", safeString(depthVideoUrl));
        stringVars.put("DEPTH_FRAME0_IMAGE", safeString(depthFrame0Url));
        stringVars.put("CASTING_FACE_IMAGE", safeString(primaryFace));

        Map<String, Number> numericVars = new LinkedHashMap<>();
        numericVars.put("WIDTH", width);
        numericVars.put("HEIGHT", height);
        numericVars.put("FPS", fps);
        numericVars.put("NUM_FRAMES", numFrames);
        numericVars.put("STEPS", steps);
        numericVars.put("CFG", cfg);
        numericVars.put("MOTION_STRENGTH", motionStrength);
        numericVars.put("IMAGE_FIDELITY", imageFidelity);
        numericVars.put("SEED", seed);

        return templateRegistry.compile(workflowCode, stringVars, numericVars);
    }

    /**
     * 若对象存储已开启，则将生成的尾帧 DataURI 或远端链接永久转存至 MinIO
     *
     * @param imageUrl  原始图片链接或 DataURI
     * @param mimeType  MIME 类型
     * @param userId    作者 ID
     * @param workId    作品 ID
     * @param shotId    镜头 ID
     * @return 永久访问直链或原链接
     */
    private String persistImageIfEnabled(String imageUrl,
                                         String mimeType,
                                         Long userId,
                                         Long workId,
                                         Long shotId) {
        if (mediaStorageService == null || !mediaStorageService.isObjectStorageEnabled()) {
            return imageUrl;
        }
        try {
            String trimmed = imageUrl.trim();
            if (trimmed.startsWith("data:")) {
                ScribeMediaUploadVO uploaded = mediaStorageService.uploadBase64(
                        trimmed,
                        "shot_" + shotId + "_end_frame.png",
                        mimeType,
                        "image",
                        userId,
                        workId,
                        "storyboard");
                return uploaded.getUrl();
            }
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                ScribeMediaUploadVO uploaded = mediaStorageService.persistRemoteUrl(
                        trimmed, "image", userId, workId, "storyboard");
                return uploaded.getUrl();
            }
        } catch (Exception e) {
            log.warn("尾帧图片转存 MinIO 失败，降级保留原始链接, workId={}, shotId={}, err={}",
                    workId, shotId, e.getMessage());
        }
        return imageUrl;
    }

    /**
     * 在分镜集中定位指定镜头，找不到抛出 404
     *
     * @param episode 分镜集视图
     * @param shotId  目标镜头 ID
     * @return 目标镜头视图
     */
    private static StoryboardShotVO findShotOrThrow(StoryboardEpisodeVO episode, Long shotId) {
        if (episode == null || episode.getShots() == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "分镜集不存在");
        }
        String target = String.valueOf(shotId);
        return episode.getShots().stream()
                .filter(s -> target.equals(s.getId()))
                .findFirst()
                .orElseThrow(() -> new BizException(HttpStatus.NOT_FOUND, "指定分镜集下未找到镜头 ID: " + shotId));
    }

    /**
     * 从镜头抽卡池提取指定槽位的图片地址（优先已选中项）
     *
     * @param shot              镜头视图
     * @param kind              槽位类型
     * @param allowGenericImage 当精确槽位为空时是否允许兜底取普通图片 Take（仅用于 keyframe）
     * @return 图片地址或 null
     */
    private static String resolveTakeImageUrl(StoryboardShotVO shot, String kind, boolean allowGenericImage) {
        List<ShotTakeDTO> takes = shot.getTakes();
        if (takes == null || takes.isEmpty()) {
            return null;
        }
        // 1. 优先命中精确槽位且已选中
        for (ShotTakeDTO t : takes) {
            if (t != null && kind.equals(t.getKind()) && Boolean.TRUE.equals(t.getSelected())
                    && StringUtils.hasText(t.getImageUrl())) {
                return t.getImageUrl().trim();
            }
        }
        // 2. 命中精确槽位任意一条
        for (ShotTakeDTO t : takes) {
            if (t != null && kind.equals(t.getKind()) && StringUtils.hasText(t.getImageUrl())) {
                return t.getImageUrl().trim();
            }
        }
        // 3. 仅 keyframe 允许回退到已选中视频 Take 的封面或其它非深度图
        if (allowGenericImage) {
            for (ShotTakeDTO t : takes) {
                if (t != null && !"depth_frame0".equals(t.getKind()) && !"end_frame".equals(t.getKind())
                        && Boolean.TRUE.equals(t.getSelected()) && StringUtils.hasText(t.getImageUrl())) {
                    return t.getImageUrl().trim();
                }
            }
        }
        return null;
    }

    /**
     * 从镜头抽卡池提取指定槽位的视频地址（优先已选中项）
     *
     * @param shot 镜头视图
     * @param kind 槽位类型
     * @return 视频地址或 null
     */
    private static String resolveTakeVideoUrl(StoryboardShotVO shot, String kind) {
        List<ShotTakeDTO> takes = shot.getTakes();
        if (takes == null || takes.isEmpty()) {
            return null;
        }
        for (ShotTakeDTO t : takes) {
            if (t != null && kind.equals(t.getKind()) && Boolean.TRUE.equals(t.getSelected())
                    && StringUtils.hasText(t.getVideoUrl())) {
                return t.getVideoUrl().trim();
            }
        }
        for (ShotTakeDTO t : takes) {
            if (t != null && kind.equals(t.getKind()) && StringUtils.hasText(t.getVideoUrl())) {
                return t.getVideoUrl().trim();
            }
        }
        return null;
    }

    /**
     * 解析是否自动附加角色定妆正脸（请求显式参数优先，否则读取镜头 videoConfig，默认 true）
     *
     * @param reqFlag 请求开关
     * @param cfg     镜头控速配置
     * @return true 表示自动聚合角色定妆正脸
     */
    private static boolean resolveAttachCastingFlag(Boolean reqFlag, ShotVideoConfigDTO cfg) {
        if (reqFlag != null) {
            return reqFlag;
        }
        if (cfg != null && cfg.getAttachCastingRefs() != null) {
            return cfg.getAttachCastingRefs();
        }
        return true;
    }

    /**
     * 拼装正向提示词并自动融合镜头物理/身份锁词
     *
     * @param reqPrompt    请求覆写提示词
     * @param workflowCode 模板编码
     * @param shot         分镜镜头
     * @return 正向提示词
     */
    private static String resolvePositivePrompt(String reqPrompt, String workflowCode, StoryboardShotVO shot) {
        String base;
        if (StringUtils.hasText(reqPrompt)) {
            base = reqPrompt.trim();
        } else if (ComfyUiWorkflowTemplateRegistry.WF_DEPTH_KEYFRAME.equals(workflowCode)) {
            base = firstNonBlank(shot.getImagePrompt(), shot.getVisualAction(), shot.getVideoPrompt());
        } else {
            base = firstNonBlank(shot.getVideoPrompt(), shot.getImagePrompt(), shot.getVisualAction());
        }
        if (!StringUtils.hasText(base)) {
            base = "cinematic smooth shot, consistent character appearance, natural lighting";
        }
        if (shot.getVideoConfig() != null && StringUtils.hasText(shot.getVideoConfig().getStabilityAnchor())) {
            String anchor = shot.getVideoConfig().getStabilityAnchor().trim();
            if (!base.contains(anchor)) {
                base = base + ", " + anchor;
            }
        }
        return base;
    }

    /**
     * 合并画风圣经负向词与安全防漂移护栏词
     *
     * @param baseNeg   基础负向词
     * @param guardrail 护栏负向词
     * @return 合并后的负向词
     */
    private static String mergeNegativePrompts(String baseNeg, String guardrail) {
        if (!StringUtils.hasText(baseNeg)) {
            return guardrail;
        }
        return baseNeg.trim() + ", " + guardrail;
    }

    /**
     * 将画幅比例换算为 16 像素对齐的推荐宽高（视频模型与首帧出图采用不同清晰度档位）
     *
     * @param aspectRatio 画幅比例（9:16 / 16:9 / 1:1）
     * @param isImage     true 表示静态首帧模板，false 表示视频模型模板
     * @return [width, height]
     */
    private static int[] resolveDimensions(String aspectRatio, boolean isImage) {
        if ("16:9".equals(aspectRatio)) {
            return isImage ? new int[]{1280, 720} : new int[]{832, 480};
        }
        if ("1:1".equals(aspectRatio)) {
            return isImage ? new int[]{1024, 1024} : new int[]{720, 720};
        }
        return isImage ? new int[]{720, 1280} : new int[]{480, 832};
    }

    /**
     * 将目标帧率与时长对齐至 Wan 2.1/2.2 要求的 {@code 4k + 1} 帧数规则
     *
     * @param fps         目标帧率
     * @param durationSec 镜头时长（秒）
     * @return 对齐后的总帧数（最低 17 帧）
     */
    static int alignWanFrameCount(int fps, int durationSec) {
        int raw = Math.max(16, fps * durationSec);
        int aligned = (raw / 4) * 4 + 1;
        return Math.max(17, aligned);
    }

    /**
     * 构建脱敏的任务输入快照（严格剔除任何鉴权密钥）
     *
     * @param workflowCode    模板编码
     * @param mode            生成模式
     * @param prompt          正向提示词
     * @param negativePrompt  负向提示词
     * @param startFrameUrl   首帧地址
     * @param endFrameUrl     尾帧地址
     * @param depthVideoUrl   深度视频地址
     * @param depthFrame0Url  首帧深度图地址
     * @param castingFaceUrls 角色定妆正脸列表
     * @param width           宽
     * @param height          高
     * @param fps             帧率
     * @param durationSec     时长
     * @param numFrames       帧数
     * @param steps           步数
     * @param cfg             CFG
     * @param motionStrength  运动幅度
     * @param imageFidelity   忠实度
     * @param seed            随机种子
     * @param providerBaseUrl 提供商地址（不含密钥）
     * @return 安全快照映射
     */
    private static Map<String, Object> buildSafeSnapshot(String workflowCode,
                                                         String mode,
                                                         String prompt,
                                                         String negativePrompt,
                                                         String startFrameUrl,
                                                         String endFrameUrl,
                                                         String depthVideoUrl,
                                                         String depthFrame0Url,
                                                         List<String> castingFaceUrls,
                                                         int width,
                                                         int height,
                                                         int fps,
                                                         int durationSec,
                                                         int numFrames,
                                                         int steps,
                                                         double cfg,
                                                         double motionStrength,
                                                         double imageFidelity,
                                                         long seed,
                                                         String providerBaseUrl) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("workflowCode", workflowCode);
        map.put("mode", mode);
        map.put("prompt", prompt);
        map.put("negativePrompt", negativePrompt);
        map.put("startFrameUrl", startFrameUrl);
        map.put("endFrameUrl", endFrameUrl);
        map.put("depthVideoUrl", depthVideoUrl);
        map.put("depthFrame0Url", depthFrame0Url);
        map.put("castingFaceUrls", castingFaceUrls);
        map.put("width", width);
        map.put("height", height);
        map.put("fps", fps);
        map.put("durationSec", durationSec);
        map.put("numFrames", numFrames);
        map.put("steps", steps);
        map.put("cfg", cfg);
        map.put("motionStrength", motionStrength);
        map.put("imageFidelity", imageFidelity);
        map.put("seed", seed);
        if (StringUtils.hasText(providerBaseUrl)) {
            map.put("providerBaseUrl", providerBaseUrl.trim());
        }
        return map;
    }

    /**
     * 按模板类型生成清晰的回写 Take 标签
     *
     * @param workflowCode 模板编码
     * @param takeKind     槽位类型
     * @return Take 标签文案
     */
    private static String buildResultTakeLabel(String workflowCode, String takeKind) {
        if ("keyframe".equals(takeKind)) {
            return "3D 深度对齐首帧 · AI";
        }
        if (ComfyUiWorkflowTemplateRegistry.WF_V2V_DEPTH_REF.equals(workflowCode)) {
            return "3D Depth 强控重绘成片";
        }
        if (ComfyUiWorkflowTemplateRegistry.WF_I2V_FIRST_LAST.equals(workflowCode)) {
            return "首尾帧控速成片";
        }
        return "AI 异步视频成片";
    }

    /**
     * 静默查询作品画风圣经，异常或未装配时不阻断主流程
     *
     * @param workId 作品 ID
     * @return 画风圣经或 null
     */
    private WorkStyleBibleVO fetchStyleBibleQuietly(Long workId) {
        if (castingService == null || workId == null) {
            return null;
        }
        try {
            return castingService.getStyleBible(workId);
        } catch (Exception e) {
            log.debug("读取作品画风圣经失败（忽略继续）, workId={}, err={}", workId, e.getMessage());
            return null;
        }
    }

    /**
     * 将任务实体转换为响应视图对象
     *
     * @param entity 任务实体
     * @return 任务视图
     */
    private VideoJobVO toVO(ScribeVideoJob entity) {
        VideoJobVO vo = new VideoJobVO();
        vo.setId(String.valueOf(entity.getId()));
        vo.setWorkId(entity.getWorkId() != null ? String.valueOf(entity.getWorkId()) : null);
        vo.setEpisodeId(entity.getEpisodeId() != null ? String.valueOf(entity.getEpisodeId()) : null);
        vo.setShotId(entity.getShotId() != null ? String.valueOf(entity.getShotId()) : null);
        vo.setStudio3dJobId(entity.getStudio3dJobId() != null ? String.valueOf(entity.getStudio3dJobId()) : null);
        vo.setProviderCode(entity.getProviderCode());
        vo.setWorkflowCode(entity.getWorkflowCode());
        vo.setMode(entity.getMode());
        vo.setExternalTaskId(entity.getExternalTaskId());
        vo.setStatus(entity.getStatus());
        vo.setProgress(entity.getProgress() != null ? entity.getProgress() : 0);
        vo.setResultUrl(entity.getResultUrl());
        vo.setResultTakeId(entity.getResultTakeId());
        vo.setErrorMessage(entity.getErrorMessage());
        vo.setCostMs(entity.getCostMs());
        vo.setRequestSnapshot(readSnapshot(entity.getRequestSnapshotJson()));
        vo.setCompiledWorkflowJson(entity.getCompiledWorkflowJson());
        vo.setCreatedAt(entity.getCreateTime());
        vo.setUpdatedAt(entity.getUpdateTime());
        return vo;
    }

    /**
     * 校验当前登录态并返回用户 ID
     *
     * @return 当前用户 ID
     */
    private Long requireUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BizException(HttpStatus.UNAUTHORIZED, "未获取到当前用户");
        }
        return userId;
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
     * 校验当前用户对作品的归属权限
     *
     * @param workId 作品 ID
     */
    private void requireWorkAccess(Long workId) {
        if (workGuard != null && workId != null) {
            workGuard.requireOwnedWork(workId);
        }
    }

    /**
     * 查询并校验当前用户对视频任务的归属权
     *
     * @param jobId 任务主键 ID
     * @return 任务实体
     */
    private ScribeVideoJob requireOwnedJob(Long jobId) {
        Long userId = requireUserId();
        ScribeVideoJob job = jobId == null ? null : videoJobMapper.selectById(jobId);
        if (job == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "视频生成任务不存在");
        }
        if (!isAdmin(userId) && !Objects.equals(job.getUserId(), userId)) {
            throw new BizException(HttpStatus.NOT_FOUND, "视频生成任务不存在");
        }
        return job;
    }

    /**
     * 安全序列化对象为 JSON 字符串
     *
     * @param value    待序列化对象
     * @param fallback 异常降级值
     * @return JSON 文本
     */
    private static String writeJson(Object value, String fallback) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JacksonException e) {
            return fallback;
        }
    }

    /**
     * 安全反序列化任务快照 JSON
     *
     * @param raw JSON 文本
     * @return 快照映射（解析失败返回空 Map）
     */
    private static Map<String, Object> readSnapshot(String raw) {
        if (!StringUtils.hasText(raw)) {
            return Collections.emptyMap();
        }
        try {
            return JSON.readValue(raw, SNAPSHOT_MAP_TYPE);
        } catch (JacksonException e) {
            return Collections.emptyMap();
        }
    }

    /**
     * 计算任务从创建时间到现在的耗时毫秒数
     *
     * @param createTime 创建时间
     * @return 耗时毫秒数
     */
    private static long calcElapsedMs(LocalDateTime createTime) {
        if (createTime == null) {
            return 0L;
        }
        return Math.max(0L, Duration.between(createTime, LocalDateTime.now()).toMillis());
    }

    /**
     * 返回首个非空白字符串（已 trim）
     *
     * @param candidates 候选字符串数组
     * @return 首个非空白文本或 null
     */
    private static String firstNonBlank(String... candidates) {
        if (candidates == null) {
            return null;
        }
        for (String c : candidates) {
            if (StringUtils.hasText(c)) {
                return c.trim();
            }
        }
        return null;
    }

    /**
     * 依次解析非空浮点值
     *
     * @param primary   优先值
     * @param secondary 次优值
     * @param fallback  默认值
     * @return 最终数值
     */
    private static double resolveDouble(Double primary, Double secondary, double fallback) {
        if (primary != null) {
            return primary;
        }
        if (secondary != null) {
            return secondary;
        }
        return fallback;
    }

    /**
     * 空值安全字符串
     *
     * @param raw 原始值
     * @return 非空字符串
     */
    private static String safeString(String raw) {
        return raw == null ? "" : raw;
    }

    /**
     * 去空白，空白返回 null
     *
     * @param raw 原始文本
     * @return 规范文本或 null
     */
    private static String trimToNull(String raw) {
        return StringUtils.hasText(raw) ? raw.trim() : null;
    }

    /**
     * 截断超长字符串
     *
     * @param raw 原始文本
     * @param max 最大长度
     * @return 截断后文本
     */
    private static String truncate(String raw, int max) {
        if (raw == null || raw.length() <= max) {
            return raw == null ? "" : raw;
        }
        return raw.substring(0, max) + "...";
    }
}
