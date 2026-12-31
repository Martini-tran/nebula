package com.nebula.commerce.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.nebula.commerce.dto.EcomImageGenerateRequest;
import com.nebula.commerce.dto.EcomPersistMediaRequest;
import com.nebula.commerce.entity.EcomProject;
import com.nebula.commerce.entity.EcomShotTake;
import com.nebula.commerce.mapper.EcomProjectMapper;
import com.nebula.commerce.vo.EcomImageGenerateResultVO;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.exception.BizException;
import com.nebula.common.media.image.AspectRatioSizeMapper;
import com.nebula.common.media.image.ImageGenerationGateway;
import com.nebula.common.media.preview.MediaThumbnailService;
import com.nebula.common.media.storage.MediaStorageService;
import com.nebula.common.media.storage.MediaUploadContext;
import com.nebula.common.media.storage.MediaUploadResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 电商带货媒体上传、AI 生图与多模态审图业务服务
 * 1. 基于公共 {@code nebula-sdk-media} 统一提供商品实拍图、分镜首帧与生成视频的对象存储归档（命名空间 {@code commerce}）
 * 2. 提供一键上传分镜 Take 并自动绑定/选定、AI 生图（文生图与商品参考图图生图）及审图缩略图压缩能力
 *
 * @date: 2026-12-31 10:08:00
 * @author xiangqian
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EcomMediaService {

    /**
     * 电商对象存储路径命名空间前缀
     */
    public static final String NAMESPACE = "commerce";

    /**
     * 电商媒体允许的业务分类白名单
     */
    public static final Set<String> ALLOWED_CATEGORIES = Set.of(
            "product", "storyboard", "video", "talent", "scene", "cover");

    /**
     * 公共媒体存储引擎
     */
    private final MediaStorageService mediaStorageService;

    /**
     * 公共 AI 生图网关
     */
    private final ImageGenerationGateway imageGenerationGateway;

    /**
     * 公共多模态审图缩略图服务
     */
    private final MediaThumbnailService mediaThumbnailService;

    /**
     * 带货项目数据访问接口（用于校验项目归属权）
     */
    private final EcomProjectMapper projectMapper;

    /**
     * 电商分镜与 Take 池管理服务
     */
    private final EcomStoryboardService storyboardService;

    /**
     * 上传单张图片或单个视频至电商命名空间对象存储
     *
     * @param file      上传文件
     * @param userId    当前用户ID
     * @param projectId 可选带货项目ID（传入时校验归属权）
     * @param category  业务分类（默认 product）
     * @return 上传结果视图
     */
    public MediaUploadResult uploadMultipart(MultipartFile file, Long userId, Long projectId, String category) {
        if (file == null || file.isEmpty()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "上传文件不能为空");
        }
        if (projectId != null) {
            requireOwnedProject(userId, projectId);
        }
        String safeCategory = StringUtils.hasText(category) ? category.trim() : "product";
        MediaUploadContext ctx = new MediaUploadContext(
                NAMESPACE, userId, projectId, safeCategory, null, ALLOWED_CATEGORIES);
        return mediaStorageService.uploadStream(
                file::getInputStream, file.getSize(), file.getOriginalFilename(), file.getContentType(), ctx);
    }

    /**
     * 拉取外部公网图片或视频 URL 并永久转存至电商对象存储
     *
     * @param userId 当前用户ID
     * @param req    转存请求
     * @return 转存结果视图
     */
    public MediaUploadResult persistRemoteUrl(Long userId, EcomPersistMediaRequest req) {
        if (req == null || !StringUtils.hasText(req.getUrl())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "远端媒体 URL 不能为空");
        }
        if (req.getProjectId() != null) {
            requireOwnedProject(userId, req.getProjectId());
        }
        String safeCategory = StringUtils.hasText(req.getCategory()) ? req.getCategory().trim() : "storyboard";
        MediaUploadContext ctx = new MediaUploadContext(
                NAMESPACE, userId, req.getProjectId(), safeCategory, req.getExpectedKind(), ALLOWED_CATEGORIES);
        return mediaStorageService.persistRemoteUrl(req.getUrl(), ctx);
    }

    /**
     * 一步上传分镜首帧图或生成视频并写入分镜 Take 池（可选自动设为当前选定版本）
     *
     * @param userId     当前用户ID
     * @param projectId  带货项目ID
     * @param shotId     分镜镜头ID
     * @param file       主媒体文件（图片或视频）
     * @param poster     可选视频封面图片文件
     * @param label      可选版本标签
     * @param modelCode  可选生成模型编码
     * @param promptCode 可选提示词模板编码
     * @param promptUsed 可选实际使用提示词
     * @param select     是否自动选定为当前镜头入片版本（默认 true）
     * @return 包含媒体上传结果与新创建的 Take 记录的汇总映射
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> uploadShotTake(Long userId,
                                              Long projectId,
                                              Long shotId,
                                              MultipartFile file,
                                              MultipartFile poster,
                                              String label,
                                              String modelCode,
                                              String promptCode,
                                              String promptUsed,
                                              Boolean select) {
        requireOwnedProject(userId, projectId);
        if (file == null || file.isEmpty()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "上传素材文件不能为空");
        }

        MediaUploadResult mainMedia = mediaStorageService.uploadStream(
                file::getInputStream,
                file.getSize(),
                file.getOriginalFilename(),
                file.getContentType(),
                new MediaUploadContext(NAMESPACE, userId, projectId, "storyboard", null, ALLOWED_CATEGORIES));

        boolean isVideo = "video".equals(mainMedia.getMediaKind());
        MediaUploadResult posterMedia = null;
        if (isVideo && poster != null && !poster.isEmpty()) {
            posterMedia = mediaStorageService.uploadStream(
                    poster::getInputStream,
                    poster.getSize(),
                    poster.getOriginalFilename(),
                    poster.getContentType(),
                    new MediaUploadContext(NAMESPACE, userId, projectId, "storyboard", "image", ALLOWED_CATEGORIES));
        }

        EcomShotTake take = new EcomShotTake();
        take.setTakeType(isVideo ? "video" : "keyframe");
        take.setLabel(StringUtils.hasText(label) ? label.trim() : (isVideo ? "上传视频 Take" : "上传首帧 Take"));
        take.setModelCode(StringUtils.hasText(modelCode) ? modelCode.trim() : null);
        take.setPromptCode(StringUtils.hasText(promptCode) ? promptCode.trim() : null);
        take.setPromptUsed(StringUtils.hasText(promptUsed) ? promptUsed.trim() : null);
        if (isVideo) {
            take.setVideoUrl(mainMedia.getUrl());
            if (posterMedia != null) {
                take.setImageUrl(posterMedia.getUrl());
            }
        } else {
            take.setImageUrl(mainMedia.getUrl());
        }
        take.setIsSelected(!Boolean.FALSE.equals(select) ? 1 : 0);
        take.setStatus("ready");

        EcomShotTake savedTake = storyboardService.addTake(userId, projectId, shotId, take);
        log.info("电商分镜一键上传 Take 完成, userId={}, projectId={}, shotId={}, takeId={}, kind={}, selected={}",
                userId, projectId, shotId, savedTake.getId(), mainMedia.getMediaKind(), savedTake.getIsSelected());

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("media", mainMedia);
        if (posterMedia != null) {
            resp.put("poster", posterMedia);
        }
        resp.put("take", savedTake);
        return resp;
    }

    /**
     * 查询电商 AI 生图与对象存储就绪状态
     *
     * @param userId 当前用户ID
     * @return 状态元数据映射
     */
    public Map<String, Object> imageStatus(Long userId) {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("available", imageGenerationGateway.isAvailable());
        info.put("provider", imageGenerationGateway.provider());
        info.put("defaultSize", imageGenerationGateway.defaultSize());
        info.put("supportsReferenceEdit", true);
        info.put("objectStorageEnabled", mediaStorageService.isObjectStorageEnabled(userId));
        return info;
    }

    /**
     * 执行电商 AI 生图（支持商品实拍图参考锁形图生图，并默认自动归档至 MinIO）
     *
     * @param userId 当前用户ID
     * @param req    生图请求参数
     * @return 生图结果视图
     */
    public EcomImageGenerateResultVO generateImage(Long userId, EcomImageGenerateRequest req) {
        if (req == null || !StringUtils.hasText(req.getPrompt())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "生图提示词不能为空");
        }
        if (req.getProjectId() != null) {
            requireOwnedProject(userId, req.getProjectId());
        }

        String finalPrompt = AspectRatioSizeMapper.mergePrompt(req.getPrompt(), req.getNegativePrompt());
        String targetSize = AspectRatioSizeMapper.resolveSize(
                req.getSize(), req.getAspectRatio(), imageGenerationGateway.defaultSize());
        List<String> refs = req.getReferenceImages() == null
                ? Collections.emptyList()
                : req.getReferenceImages().stream()
                        .filter(StringUtils::hasText)
                        .map(String::trim)
                        .limit(3)
                        .toList();

        ImageGenerationGateway.GeneratedImage generated = imageGenerationGateway.generate(
                new ImageGenerationGateway.ImageGenerationCommand(finalPrompt, targetSize, req.getModel(), refs));

        String finalUrl = generated.url();
        String objectKey = null;
        String storage = "inline_data_uri";

        boolean shouldPersist = !Boolean.FALSE.equals(req.getPersistToStorage());
        if (shouldPersist && mediaStorageService.isObjectStorageEnabled(userId) && StringUtils.hasText(generated.url())) {
            String safeCategory = StringUtils.hasText(req.getCategory()) ? req.getCategory().trim() : "storyboard";
            MediaUploadContext ctx = new MediaUploadContext(
                    NAMESPACE, userId, req.getProjectId(), safeCategory, "image", ALLOWED_CATEGORIES);
            MediaUploadResult uploaded = generated.url().startsWith("data:")
                    ? mediaStorageService.uploadBase64(generated.url(), "ecom-gen.jpg", generated.mimeType(), ctx)
                    : mediaStorageService.persistRemoteUrl(generated.url(), ctx);
            finalUrl = uploaded.getUrl();
            objectKey = uploaded.getObjectKey();
            storage = uploaded.getStorage();
        }

        EcomImageGenerateResultVO vo = new EcomImageGenerateResultVO();
        vo.setUrl(finalUrl);
        vo.setObjectKey(objectKey);
        vo.setStorage(storage);
        vo.setMimeType(generated.mimeType());
        vo.setWidth(generated.width());
        vo.setHeight(generated.height());
        vo.setSize(generated.size());
        vo.setMode(generated.mode());
        vo.setProvider(imageGenerationGateway.provider());
        vo.setModel(generated.model());
        vo.setRevisedPrompt(generated.revisedPrompt());
        vo.setCostMs(generated.costMs());
        vo.setCreateTime(LocalDateTime.now());
        log.info("电商 AI 生图完成, userId={}, projectId={}, mode={}, size={}, storage={}, costMs={}",
                userId, req.getProjectId(), vo.getMode(), vo.getSize(), vo.getStorage(), vo.getCostMs());
        return vo;
    }

    /**
     * 将商品或分镜图片压缩为多模态审图 JPEG 缩略图
     *
     * @param url     原图 URL 或 DataURI
     * @param maxEdge 可选最长边像素（256~768，默认 512）
     * @return 缩略图结果
     */
    public MediaThumbnailService.ThumbnailResult createPreviewThumbnail(String url, Integer maxEdge) {
        if (!StringUtils.hasText(url)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "图片地址不能为空");
        }
        MediaThumbnailService.ThumbnailResult thumb = mediaThumbnailService.toThumbnail(url, maxEdge);
        if (thumb == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "无法读取或压缩该图片地址");
        }
        return thumb;
    }

    /**
     * 校验带货项目存在且归属当前用户
     *
     * @param userId    用户ID
     * @param projectId 带货项目ID
     */
    private void requireOwnedProject(Long userId, Long projectId) {
        EcomProject project = projectMapper.selectOne(new LambdaQueryWrapper<EcomProject>()
                .eq(EcomProject::getId, projectId)
                .eq(EcomProject::getUserId, userId));
        if (project == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "带货项目不存在或无权访问");
        }
    }
}
