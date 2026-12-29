package com.nebula.scribe.memory;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 写作台 L3 混合 RAG 与上下文预算配置属性
 * 1. 控制向量切片窗口、相似度阈值、RRF 融合权重与默认上下文 Token 预算
 * 2. 当底层 {@code nebula.ai.embedding.enabled} 或 {@code nebula.ai.milvus.enabled} 未开启时自动优雅降级为关键词检索
 *
 * @author nebula
 */
@Data
@ConfigurationProperties(prefix = "nebula.scribe.rag")
public class ScribeMemoryRagProperties {

    /**
     * 是否启用 L3 混合 RAG 召回（需同时就绪 EmbeddingProvider 与 VectorStore，否则自动降级 keyword）
     */
    private boolean enabled = true;

    /**
     * 章节正文与长设定切块窗口大小（字符数）
     */
    private int chunkWindow = 500;

    /**
     * 相邻切片重叠字符数
     */
    private int chunkOverlap = 80;

    /**
     * 向量检索最小归一化得分阈值（[0,1]），低于该值过滤
     */
    private double minScore = 0.55;

    /**
     * RRF（Reciprocal Rank Fusion）平滑常数 k，行业默认 60
     */
    private int rrfK = 60;

    /**
     * RRF 融合中向量语义召回的权重
     */
    private double vectorWeight = 1.0;

    /**
     * RRF 融合中关键词/实体精确召回的权重
     */
    private double keywordWeight = 1.0;

    /**
     * 写作上下文装配未显式传入 tokenBudget 时的参考预算（仅在显式开启预算裁剪时生效）
     */
    private int defaultTokenBudget = 4000;
}
