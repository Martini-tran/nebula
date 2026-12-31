package com.nebula.commerce.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 电商 AI 生图结果视图
 * 1. 返回生成图片地址（永久直链或 DataURI）、尺寸、存储方式与调用耗时
 *
 * @date: 2026-12-31 10:08:00
 * @author xiangqian
 */
@Data
public class EcomImageGenerateResultVO {

    /**
     * 图片访问地址（已归档 MinIO 时为永久直链，否则为 DataURI）
     */
    private String url;

    /**
     * 对象存储 ObjectKey（仅落盘对象存储时有值）
     */
    private String objectKey;

    /**
     * 实际落盘方式（minio / s3 / qiniu / inline_data_uri）
     */
    private String storage;

    /**
     * 图片 MIME 类型
     */
    private String mimeType;

    /**
     * 图片像素宽度
     */
    private Integer width;

    /**
     * 图片像素高度
     */
    private Integer height;

    /**
     * 本次请求的目标尺寸规格
     */
    private String size;

    /**
     * 生图模式（t2i / i2i）
     */
    private String mode;

    /**
     * 生效的生图服务商标识
     */
    private String provider;

    /**
     * 实际使用的模型名称
     */
    private String model;

    /**
     * 上游修订后的提示词（可为空）
     */
    private String revisedPrompt;

    /**
     * 外部生图耗时（毫秒）
     */
    private Long costMs;

    /**
     * 生成完成时间
     */
    private LocalDateTime createTime;
}
