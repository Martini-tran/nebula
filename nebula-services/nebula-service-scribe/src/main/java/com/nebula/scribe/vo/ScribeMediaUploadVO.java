package com.nebula.scribe.vo;

import lombok.Data;

/**
 * 写作台媒体文件上传结果视图
 * 1. 统一承载分镜首帧图片、生成视频片段、定妆参考图与封面上传后的永久直链与元信息
 * 2. 同时供前端上传组件与 MCP 工具向调用方返回可回写的媒体地址
 *
 * @date: 2026-12-27 17:48:00
 * @author xiangqian
 */
@Data
public class ScribeMediaUploadVO {

    /**
     * 可直接访问的媒体 URL（启用 MinIO 时为公开桶永久直链，本地降级小图可能为 DataURI）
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
     * 归属业务分类：storyboard / video / casting / cover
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
     * 实际落盘方式：minio / inline_data_uri
     */
    private String storage;
}
