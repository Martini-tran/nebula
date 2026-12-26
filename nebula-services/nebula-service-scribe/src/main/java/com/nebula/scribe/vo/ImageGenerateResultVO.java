package com.nebula.scribe.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 站内 AI 生图结果视图
 * 1. 返回可直接存入定妆图集或分镜 Takes 池的图片 DataURI 及宽高元信息
 * 2. 透传生成模式（t2i/i2i）、服务商标识与耗时，便于前端标注与审计
 *
 * @date: 2026-12-26 19:02:00
 * @author xiangqian
 */
@Data
public class ImageGenerateResultVO {

    /**
     * 生成图片的 DataURI（data:image/png;base64,...）或可访问图片链接
     */
    private String url;

    /**
     * 图片 MIME 类型（如 image/png）
     */
    private String mimeType;

    /**
     * 识别到的图片宽度（像素）
     */
    private Integer width;

    /**
     * 识别到的图片高度（像素）
     */
    private Integer height;

    /**
     * 本次请求的像素尺寸规格（如 1024x1792）
     */
    private String size;

    /**
     * 生图模式：t2i（文生图）/ i2i（参考图引导图生图）
     */
    private String mode;

    /**
     * 实际承接的服务商标识（如 rova）
     */
    private String provider;

    /**
     * 实际使用的模型名（服务端默认时可能为空）
     */
    private String model;

    /**
     * 服务端修订后的提示词（可选）
     */
    private String revisedPrompt;

    /**
     * 生成耗时（毫秒）
     */
    private Long costMs;

    /**
     * 生成完成时间
     */
    private LocalDateTime createTime;
}
