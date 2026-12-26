package com.nebula.scribe.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 站内 AI 写作辅助生成请求体（对齐前端 {@code AiGenerateRequest}）
 * 1. 表达作者的写作意图（续写/润色/扩写/缩写/改写/找灵感/拆大纲/挑毛病）及局部正文上下文
 * 2. 服务端会自动结合该作品的 4 层记忆（L0/L1/L2/L3）拼装完整上下文再调用模型
 *
 * @date: 2026-12-26 18:18:00
 * @author xiangqian
 */
@Data
public class AiGenerateRequest {

    /**
     * AI 辅助动作：continue/polish/expand/condense/rewrite/brainstorm/outline/critique
     */
    @NotBlank(message = "AI 动作类型不能为空")
    private String action;

    /**
     * 所属作品ID
     */
    @NotNull(message = "作品ID不能为空")
    private Long workId;

    /**
     * 可选当前正在编辑的章节ID（用于 L1 记忆截断防剧透与衔接上章尾段）
     */
    private Long chapterId;

    /**
     * 选中的正文片段（润色/扩写/缩写/改写场景使用）
     */
    @Size(max = 20000, message = "选中文本过长")
    private String selection;

    /**
     * 光标前的上文片段（续写与找灵感场景使用）
     */
    @Size(max = 20000, message = "上文内容过长")
    private String precedingText;

    /**
     * 作者附加写作指令或修改要求
     */
    @Size(max = 2000, message = "附加要求不能超过 2000 字")
    private String instruction;

    /**
     * 风格预设：auto/plain/lyric/tense/classical
     */
    @Size(max = 32, message = "风格预设长度不合法")
    private String style;

    /**
     * 期望输出字数（可选）
     */
    @Min(value = 50, message = "期望字数不能少于 50 字")
    @Max(value = 8000, message = "期望字数不能超过 8000 字")
    private Integer targetWords;

    /**
     * 本次重点参与的设定条目ID列表（驱动 L3 精准召回与 L2 状态聚焦）
     */
    private List<Long> loreIds;
}
