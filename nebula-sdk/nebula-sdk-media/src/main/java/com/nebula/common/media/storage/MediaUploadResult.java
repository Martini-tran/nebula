package com.nebula.common.media.storage;

import lombok.Data;

/**
 * 通用媒体文件上传结果视图
 * 1. 统一承载图片、生成视频片段、参考图与成片归档后的永久直链与基础元信息
 * 2. 供短剧、电商等业务模块直接返回或转换为领域上传视图
 *
 * @date: 2026-12-31 09:56:00
 * @author xiangqian
 */
@Data
public class MediaUploadResult {

    /**
     * 可直接访问的媒体 URL（启用对象存储时为永久直链，未启用时小图可能降级为 DataURI）
     */
    private String url;

    /**
     * 对象存储 ObjectKey（仅对象存储模式有值）
     */
    private String objectKey;

    /**
     * 媒体大类：image 图片 / video 视频
     */
    private String mediaKind;

    /**
     * 归属业务分类（如 storyboard / video / casting / product / cover）
     */
    private String category;

    /**
     * 标准 MIME 类型（如 image/jpeg、video/mp4）
     */
    private String contentType;

    /**
     * 规范化后的文件名
     */
    private String fileName;

    /**
     * 文件字节大小
     */
    private Long sizeBytes;

    /**
     * 图片像素宽（仅图片有值）
     */
    private Integer width;

    /**
     * 图片像素高（仅图片有值）
     */
    private Integer height;

    /**
     * 实际落盘方式：minio / s3 / qiniu / inline_data_uri
     */
    private String storage;
}
