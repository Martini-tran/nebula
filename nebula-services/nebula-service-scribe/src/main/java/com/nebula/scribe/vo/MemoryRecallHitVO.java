package com.nebula.scribe.vo;

import lombok.Data;

import java.util.List;

/**
 * 记忆召回命中条目响应视图（L3）
 * 1. 统一表达关键词检索引擎或未来向量 RAG 引擎召回的前文细节、设定与伏笔片段
 *
 * @date: 2026-12-26 18:08:00
 * @author xiangqian
 */
@Data
public class MemoryRecallHitVO {

    /**
     * 来源类型：chapter_memory/foreshadowing/entity_state/lore/chapter_excerpt
     */
    private String sourceType;

    /**
     * 来源记录ID（字符串序列化形式）
     */
    private String sourceId;

    /**
     * 命中条目标题
     */
    private String title;

    /**
     * 命中内容摘要或正文片段
     */
    private String snippet;

    /**
     * 相关度得分（数值越高越相关）
     */
    private Double score;

    /**
     * 命中的关键词或实体名称列表
     */
    private List<String> matchedTerms;
}
