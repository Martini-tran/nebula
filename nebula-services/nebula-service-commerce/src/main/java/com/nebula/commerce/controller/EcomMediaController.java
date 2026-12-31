package com.nebula.commerce.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.stp.StpUtil;
import com.nebula.commerce.dto.EcomImageGenerateRequest;
import com.nebula.commerce.dto.EcomPersistMediaRequest;
import com.nebula.commerce.dto.EcomThumbnailRequest;
import com.nebula.commerce.service.EcomMediaService;
import com.nebula.commerce.vo.EcomImageGenerateResultVO;
import com.nebula.common.core.domain.R;
import com.nebula.common.media.preview.MediaThumbnailService;
import com.nebula.common.media.storage.MediaUploadResult;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * 电商带货媒体上传、AI 生图与多模态审图控制器
 * 1. 基于 {@code nebula-sdk-media} 提供商品实拍图/分镜视频上传、外链永久转存 MinIO 及分镜 Take 一键上传回写
 * 2. 提供 AI 生图（t2i / 商品锁形 i2i）状态查询、出图与多模态审图缩略图压缩端点
 *
 * @date: 2026-12-31 10:08:00
 * @author xiangqian
 */
@RestController
@RequestMapping("/media")
@SaCheckLogin
@RequiredArgsConstructor
public class EcomMediaController {

    /**
     * 电商媒体业务服务
     */
    private final EcomMediaService mediaService;

    /**
     * 流式上传单张图片或单个视频至电商对象存储
     *
     * @param file      媒体文件（JPEG/PNG/WebP/GIF 或 MP4/WebM/MOV）
     * @param projectId 可选带货项目ID
     * @param category  业务分类（product/storyboard/video/talent/scene/cover，默认 product）
     * @return 上传结果视图
     */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<MediaUploadResult> uploadMedia(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "projectId", required = false) Long projectId,
            @RequestParam(value = "category", required = false) String category) {
        return R.success(mediaService.uploadMultipart(file, StpUtil.getLoginIdAsLong(), projectId, category));
    }

    /**
     * 拉取外部公网图片或视频链接并永久转存至平台 MinIO
     *
     * @param req 转存请求参数
     * @return 转存结果视图
     */
    @PostMapping("/persist-url")
    public R<MediaUploadResult> persistRemoteUrl(@RequestBody EcomPersistMediaRequest req) {
        return R.success(mediaService.persistRemoteUrl(StpUtil.getLoginIdAsLong(), req));
    }

    /**
     * 一步上传分镜首帧图或生成视频并追加至目标镜头的 Take 池
     *
     * @param projectId  带货项目ID
     * @param shotId     分镜镜头ID
     * @param file       主素材文件（图片或视频）
     * @param poster     可选视频封面图文件
     * @param label      可选 Take 标签
     * @param modelCode  可选模型编码
     * @param promptCode 可选提示词模板编码
     * @param promptUsed 可选实际提示词
     * @param select     是否自动选定为当前镜头入片版本（默认 true）
     * @return 包含媒体上传结果与新建 Take 的响应
     */
    @PostMapping(value = "/projects/{projectId}/shots/{shotId}/takes/upload",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<Map<String, Object>> uploadShotTake(
            @PathVariable Long projectId,
            @PathVariable Long shotId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "poster", required = false) MultipartFile poster,
            @RequestParam(value = "label", required = false) String label,
            @RequestParam(value = "modelCode", required = false) String modelCode,
            @RequestParam(value = "promptCode", required = false) String promptCode,
            @RequestParam(value = "promptUsed", required = false) String promptUsed,
            @RequestParam(value = "select", required = false) Boolean select) {
        return R.success(mediaService.uploadShotTake(
                StpUtil.getLoginIdAsLong(), projectId, shotId, file, poster,
                label, modelCode, promptCode, promptUsed, select));
    }

    /**
     * 查询电商 AI 生图与对象存储就绪状态
     *
     * @return 状态元数据
     */
    @GetMapping("/image/status")
    public R<Map<String, Object>> imageStatus() {
        return R.success(mediaService.imageStatus(StpUtil.getLoginIdAsLong()));
    }

    /**
     * 发起电商 AI 生图（支持商品实拍参考图图生图并默认归档至 MinIO）
     *
     * @param req 生图请求参数
     * @return 生图结果视图
     */
    @PostMapping("/image/generate")
    public R<EcomImageGenerateResultVO> generateImage(@RequestBody EcomImageGenerateRequest req) {
        return R.success(mediaService.generateImage(StpUtil.getLoginIdAsLong(), req));
    }

    /**
     * 压缩商品或分镜图片为多模态审图低体积 JPEG 缩略图
     *
     * @param req 缩略图压缩请求
     * @return 压缩结果
     */
    @PostMapping("/preview-thumbnail")
    public R<MediaThumbnailService.ThumbnailResult> previewThumbnail(@RequestBody EcomThumbnailRequest req) {
        return R.success(mediaService.createPreviewThumbnail(req != null ? req.getUrl() : null,
                req != null ? req.getMaxEdge() : null));
    }
}
