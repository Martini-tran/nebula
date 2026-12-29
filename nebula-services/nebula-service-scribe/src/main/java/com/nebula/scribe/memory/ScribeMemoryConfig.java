package com.nebula.scribe.memory;

import com.nebula.common.ai.rag.EmbeddingProvider;
import com.nebula.common.ai.rag.VectorStore;
import com.nebula.scribe.mapper.ScribeChapterMapper;
import com.nebula.scribe.mapper.ScribeChapterMemoryMapper;
import com.nebula.scribe.mapper.ScribeEntityStateMapper;
import com.nebula.scribe.mapper.ScribeForeshadowingMapper;
import com.nebula.scribe.mapper.ScribeLoreEntryMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 写作台记忆检索引擎与向量索引同步装配配置
 * 1. 默认装配 {@link HybridRagScribeMemoryRetriever}：当 {@code nebula-sdk-ai-rag} 的 {@link EmbeddingProvider} 与
 *    {@link VectorStore} 均就绪时自动启用「向量语义 + 关键词 RRF 混合检索」，未启用时无损降级回 {@code keyword}
 * 2. 同时装配 {@link ScribeMemoryVectorIndexer} 负责章节/设定/记忆变更时的增量向量同步与全量重建
 *
 * @date: 2026-12-26 18:08:00
 * @author xiangqian
 */
@Configuration
@EnableConfigurationProperties(ScribeMemoryRagProperties.class)
public class ScribeMemoryConfig {

    /**
     * 注册关键词/实体基础召回器（同时作为混合 RAG 的精确召回与降级委托）
     */
    @Bean
    @ConditionalOnMissingBean
    public KeywordScribeMemoryRetriever keywordScribeMemoryRetriever(ScribeLoreEntryMapper loreMapper,
                                                                     ScribeChapterMemoryMapper chapterMemoryMapper,
                                                                     ScribeForeshadowingMapper foreshadowingMapper,
                                                                     ScribeEntityStateMapper entityStateMapper,
                                                                     ScribeChapterMapper chapterMapper) {
        return new KeywordScribeMemoryRetriever(
                loreMapper, chapterMemoryMapper, foreshadowingMapper, entityStateMapper, chapterMapper);
    }

    /**
     * 注册默认 L3 记忆召回器（混合 RAG + 自动降级 keyword）
     */
    @Bean
    @ConditionalOnMissingBean(ScribeMemoryRetriever.class)
    public ScribeMemoryRetriever scribeMemoryRetriever(KeywordScribeMemoryRetriever keywordRetriever,
                                                       ObjectProvider<EmbeddingProvider> embeddingProvider,
                                                       ObjectProvider<VectorStore> vectorStore,
                                                       ScribeMemoryRagProperties properties) {
        return new HybridRagScribeMemoryRetriever(keywordRetriever, embeddingProvider, vectorStore, properties);
    }

    /**
     * 注册作品记忆向量索引同步器（支持增量同步与全量重建）
     */
    @Bean
    @ConditionalOnMissingBean
    public ScribeMemoryVectorIndexer scribeMemoryVectorIndexer(ObjectProvider<EmbeddingProvider> embeddingProvider,
                                                               ObjectProvider<VectorStore> vectorStore,
                                                               ScribeMemoryRagProperties properties,
                                                               ScribeLoreEntryMapper loreMapper,
                                                               ScribeChapterMemoryMapper chapterMemoryMapper,
                                                               ScribeForeshadowingMapper foreshadowingMapper,
                                                               ScribeEntityStateMapper entityStateMapper,
                                                               ScribeChapterMapper chapterMapper) {
        return new ScribeMemoryVectorIndexer(
                embeddingProvider, vectorStore, properties,
                loreMapper, chapterMemoryMapper, foreshadowingMapper, entityStateMapper, chapterMapper);
    }
}
