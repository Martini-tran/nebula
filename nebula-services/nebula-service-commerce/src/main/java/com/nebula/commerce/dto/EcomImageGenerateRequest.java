package com.nebula.commerce.dto;

import lombok.Data;

import java.util.List;

/**
 * 电商 AI 生图请求参数
 * 1. 支持文生图（t2i）与商品实拍/模特参考图引导图生图（i2i，最多透传 3 张参考图）
 * 2. 支持按需将生成结果立即转存至对象存储（MinIO）返回永久直链
 *
 * @date: 2026-12-31 10:08:00
 * @author xiangqian
 */
@Data
public class EcomImageGenerateRequest {

    /**
     * 正向生图提示词
     */
    private String prompt;

    /**
     * 可选负向排除词（如水印、文字乱码、畸变）
     */
    private String negativePrompt;

    /**
     * 目标画幅比例（如 9:16、16:9、3:4、1:1）
     */
    private String aspectRatio;

    /**
     * 可选显式像素尺寸（如 1024x1792，优先于 aspectRatio）
     */
    private String size;

    /**
     * 可选覆盖生图模型名称
     */
    private String model;

    /**
     * 可选参考图列表（商品实拍白底图、模特/场景参考图，支持 DataURI 或公网 HTTP(S) URL）
     */
    private List<String> referenceImages;

    /**
     * 是否立即归档至对象存储（默认 true；对象存储未启用时自动回退 DataURI）
     */
    private Boolean persistToStorage;

    /**
     * 可选归属带货项目ID（用于对象存储目录归类与权限校验）
     */
    private Long projectId;

    /**
     * 可选归档分类（默认 storyboard，可选 product / talent / scene / cover）
     */
    private String category;
}
