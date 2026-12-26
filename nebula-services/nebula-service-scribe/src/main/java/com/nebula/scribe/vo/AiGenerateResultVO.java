package com.nebula.scribe.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 站内 AI 写作辅助生成响应视图（对齐前端 {@code AiGenerateResult}）
 * 1. 返回生成正文、灵感/大纲多选列表、Token 消耗及生成时间
 *
 * @date: 2026-12-26 18:18:00
 * @author xiangqian
 */
@Data
public class AiGenerateResultVO {

    /**
     * 本次生成记录唯一标识
     */
    private String id;

    /**
     * 执行的 AI 动作类型
     */
    private String action;

    /**
     * 生成的主体文本内容
     */
    private String content;

    /**
     * 找灵感（brainstorm）与拆大纲（outline）场景下的候选条目列表
     */
    private List<String> options;

    /**
     * 本次推理消耗的 Token 数
     */
    private Integer tokensUsed;

    /**
     * 生成完成时间
     */
    private LocalDateTime createTime;
}
