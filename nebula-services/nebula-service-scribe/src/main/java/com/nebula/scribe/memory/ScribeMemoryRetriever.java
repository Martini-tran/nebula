package com.nebula.scribe.memory;

import com.nebula.scribe.vo.MemoryRecallHitVO;

import java.util.List;

/**
 * 作品长期记忆召回扩展接口（L3）
 * 1. 解耦「写作记忆装配」与底层检索实现：V1 默认提供零向量库依赖的 MySQL 关键词/实体命中检索
 * 2. 后续作品达到百万字级或接入 Embedding 模型时，可无缝替换为基于 {@code nebula-sdk-ai-rag} 的向量混合检索实现
 *
 * @date: 2026-12-26 18:08:00
 * @author xiangqian
 */
public interface ScribeMemoryRetriever {

    /**
     * 返回当前检索引擎类型标识（如 {@code keyword} 或 {@code vector_rag}）
     *
     * @return 检索引擎标识
     */
    String retrieverType();

    /**
     * 根据查询语句与焦点设定条目ID，从作品历史记忆与正文中召回最相关的 Top-K 片段
     *
     * @param workId       作品ID
     * @param query        检索关键词或场景描述（可为空）
     * @param focusLoreIds 当前场景出场或关注的设定条目ID列表（可为空）
     * @param limit        最多返回条数
     * @return 按相关度降序排列的命中列表
     */
    List<MemoryRecallHitVO> recall(Long workId, String query, List<Long> focusLoreIds, int limit);
}
