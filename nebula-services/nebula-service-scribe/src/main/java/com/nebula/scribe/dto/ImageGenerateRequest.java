package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 站内 AI 生图请求参数
 * 1. 承载文生图与参考图引导图生图的提示词、画幅/像素尺寸、负向词及参考图列表
 * 2. 面向视觉定妆（角色/场景/道具多视角出图）与短剧分镜首帧抽卡统一复用
 *
 * @date: 2026-12-26 19:02:00
 * @author xiangqian
 */
@Data
public class ImageGenerateRequest {

    /**
     * 正向生图提示词（必填，建议包含主体、服化道、构图、光影与画风）
     */
    @NotBlank(message = "生图提示词不能为空")
    @Size(max = 4000, message = "生图提示词不能超过 4000 字")
    private String prompt;

    /**
     * 可选负向排除提示词（会自动拼入生成约束中）
     */
    @Size(max = 1000, message = "负向提示词不能超过 1000 字")
    private String negativePrompt;

    /**
     * 目标画幅比例（9:16 / 16:9 / 3:4 / 1:1），未传 size 时自动换算为对应像素尺寸
     */
    @Size(max = 16, message = "画幅格式过长")
    private String aspectRatio;

    /**
     * 显式像素尺寸（如 1024x1792），优先级高于 aspectRatio
     */
    @Size(max = 32, message = "尺寸格式过长")
    private String size;

    /**
     * 可选模型覆盖名称（留空则走服务端默认配置）
     */
    @Size(max = 80, message = "模型名称过长")
    private String model;

    /**
     * 可选参考图列表（最多 3 张，支持 DataURI 或公网 HTTP(S) URL；非空时自动走图生图编辑接口保持人物/场景一致）
     */
    @Size(max = 3, message = "单次最多附带 3 张参考图")
    private List<String> referenceImages;
}
