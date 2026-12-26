package com.nebula.scribe.memory;

import com.nebula.scribe.mapper.ScribeChapterMapper;
import com.nebula.scribe.mapper.ScribeChapterMemoryMapper;
import com.nebula.scribe.mapper.ScribeEntityStateMapper;
import com.nebula.scribe.mapper.ScribeForeshadowingMapper;
import com.nebula.scribe.mapper.ScribeLoreEntryMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 写作台记忆检索引擎装配配置
 * 1. 默认装配基于 MySQL 实体与关键词加权的 {@link KeywordScribeMemoryRetriever}
 * 2. 后续引入 {@code nebula-sdk-ai-rag} 向量检索时，只需注册自定义 {@link ScribeMemoryRetriever} Bean 即可自动覆盖
 *
 * @date: 2026-12-26 18:08:00
 * @author xiangqian
 */
@Configuration
public class ScribeMemoryConfig {

    /**
     * 注册默认记忆召回器（零向量库依赖）
     *
     * @param loreMapper          设定条目 Mapper
     * @param chapterMemoryMapper 单章记忆卡 Mapper
     * @param foreshadowingMapper 伏笔账本 Mapper
     * @param entityStateMapper   实体状态 Mapper
     * @param chapterMapper       章节 Mapper
     * @return 默认记忆召回实现
     */
    @Bean
    @ConditionalOnMissingBean(ScribeMemoryRetriever.class)
    public ScribeMemoryRetriever scribeMemoryRetriever(ScribeLoreEntryMapper loreMapper,
                                                       ScribeChapterMemoryMapper chapterMemoryMapper,
                                                       ScribeForeshadowingMapper foreshadowingMapper,
                                                       ScribeEntityStateMapper entityStateMapper,
                                                       ScribeChapterMapper chapterMapper) {
        return new KeywordScribeMemoryRetriever(
                loreMapper, chapterMemoryMapper, foreshadowingMapper, entityStateMapper, chapterMapper);
    }
}
