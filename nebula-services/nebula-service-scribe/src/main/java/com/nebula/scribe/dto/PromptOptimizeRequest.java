package com.nebula.scribe.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * AI 自动诊断并生成候选优化提示词请求体
 * 1. 基于当前生效版本与历史精修缺陷样本，生成一条 {@code draft} 候选版本供人工对比发布
 *
 * @date: 2026-12-27 23:25:00
 * @author xiangqian
 */
@Data
public class PromptOptimizeRequest {

    /**
     * 本次优化的核心目标（如「提升手部细节稳定性与古风电影布光质感」）
     */
    @Size(max = 500, message = "优化目标不能超过 500 字符")
    private String goal;

    /**
     * 可选额外约束或参考案例说明
     */
    @Size(max = 1000, message = "补充说明不能超过 1000 字符")
    private String extraGuidance;

    /**
     * 是否同步刷新分类标签与适配模型字段（默认 true）
     */
    private Boolean autoClassify;
}
