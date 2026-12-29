package com.nebula.scribe.memory;

import com.nebula.common.ai.rag.EmbeddingProvider;
import com.nebula.common.ai.rag.VectorChunk;
import com.nebula.common.ai.rag.VectorMatch;
import com.nebula.common.ai.rag.VectorQuery;
import com.nebula.common.ai.rag.VectorRecord;
import com.nebula.common.ai.rag.VectorStore;
import com.nebula.scribe.entity.ScribeChapter;
import com.nebula.scribe.entity.ScribeChapterMemory;
import com.nebula.scribe.entity.ScribeEntityState;
import com.nebula.scribe.entity.ScribeForeshadowing;
import com.nebula.scribe.entity.ScribeLoreEntry;
import com.nebula.scribe.mapper.ScribeChapterMapper;
import com.nebula.scribe.mapper.ScribeChapterMemoryMapper;
import com.nebula.scribe.mapper.ScribeEntityStateMapper;
import com.nebula.scribe.mapper.ScribeForeshadowingMapper;
import com.nebula.scribe.mapper.ScribeLoreEntryMapper;
import com.nebula.scribe.vo.MemoryRecallHitVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 混合 RAG 召回器与向量索引同步器单元测试（含离线 Recall@5 / MRR 基准对比）
 */
class HybridRagScribeMemoryRetrieverTest {

    private ScribeLoreEntryMapper loreMapper;
    private ScribeChapterMemoryMapper chapterMemoryMapper;
    private ScribeForeshadowingMapper foreshadowingMapper;
    private ScribeEntityStateMapper entityStateMapper;
    private ScribeChapterMapper chapterMapper;
    private KeywordScribeMemoryRetriever keywordRetriever;
    private ScribeMemoryRagProperties properties;
    private InMemoryVectorStore vectorStore;

    @BeforeEach
    void setUp() {
        loreMapper = mock(ScribeLoreEntryMapper.class);
        chapterMemoryMapper = mock(ScribeChapterMemoryMapper.class);
        foreshadowingMapper = mock(ScribeForeshadowingMapper.class);
        entityStateMapper = mock(ScribeEntityStateMapper.class);
        chapterMapper = mock(ScribeChapterMapper.class);
        when(loreMapper.selectList(any())).thenReturn(List.of());
        when(chapterMemoryMapper.selectList(any())).thenReturn(List.of());
        when(foreshadowingMapper.selectList(any())).thenReturn(List.of());
        when(entityStateMapper.selectList(any())).thenReturn(List.of());
        when(chapterMapper.selectList(any())).thenReturn(List.of());

        keywordRetriever = new KeywordScribeMemoryRetriever(
                loreMapper, chapterMemoryMapper, foreshadowingMapper, entityStateMapper, chapterMapper);
        properties = new ScribeMemoryRagProperties();
        properties.setMinScore(0.60);
        vectorStore = new InMemoryVectorStore();
    }

    @Test
    void shouldFallbackToKeywordWhenVectorStoreAbsent() {
        HybridRagScribeMemoryRetriever retriever = new HybridRagScribeMemoryRetriever(
                keywordRetriever, providerOf(null), providerOf(null), properties);

        assertFalse(retriever.isVectorReady());
        assertEquals("keyword", retriever.retrieverType());
    }

    @Test
    void shouldRecallSemanticallyAndFuseWithKeywordUsingRrf() {
        EmbeddingProvider embedder = semanticStubEmbedder();
        ScribeMemoryVectorIndexer indexer = new ScribeMemoryVectorIndexer(
                providerOf(embedder), providerOf(vectorStore), properties,
                loreMapper, chapterMemoryMapper, foreshadowingMapper, entityStateMapper, chapterMapper);

        // 章节 101：仅包含隐晦原文（不含“丧命”“逃脱”等关键词）
        ScribeChapter ch101 = new ScribeChapter();
        ch101.setId(101L);
        ch101.setWorkId(1L);
        ch101.setTitle("第3章 悬崖绝境");
        ch101.setContent("沈砚命悬一线，咬破指尖捏碎古玉遁符，借阵光自幽谷脱身。");
        indexer.indexChapter(ch101);

        // 伏笔 201：同时包含“青铜玉佩”关键词与语义
        ScribeForeshadowing fs201 = new ScribeForeshadowing();
        fs201.setId(201L);
        fs201.setWorkId(1L);
        fs201.setTitle("青铜玉佩裂痕");
        fs201.setDetail("青铜玉佩在第8章抵挡雷劫时已经彻底碎裂，无法再激发护主阵法。");
        fs201.setStatus("open");
        indexer.indexForeshadowing(fs201);

        when(chapterMapper.selectList(any())).thenReturn(List.of(ch101));
        when(foreshadowingMapper.selectList(any())).thenReturn(List.of(fs201));

        HybridRagScribeMemoryRetriever retriever = new HybridRagScribeMemoryRetriever(
                keywordRetriever, providerOf(embedder), providerOf(vectorStore), properties);
        assertEquals("hybrid_rag", retriever.retrieverType());

        // 1. 纯语义同义改写查询：关键词检索命中为 0，但混合 RAG 通过向量召回命中 ch101
        List<MemoryRecallHitVO> keywordOnly = keywordRetriever.recall(1L, "主角第一次差点丧命是怎么逃脱的", List.of(), 5);
        List<MemoryRecallHitVO> hybridSemantic = retriever.recall(1L, "主角第一次差点丧命是怎么逃脱的", List.of(), 5);

        assertTrue(keywordOnly.isEmpty(), "原版关键词检索无法命中无字面重叠的语义查询");
        assertFalse(hybridSemantic.isEmpty(), "混合 RAG 应通过语义向量召回悬崖绝境章节");
        assertEquals("chapter_excerpt", hybridSemantic.getFirst().getSourceType());
        assertEquals("101", hybridSemantic.getFirst().getSourceId());
        assertTrue(hybridSemantic.getFirst().getMatchedTerms().contains("semantic_rag"));

        // 2. 双路共同命中时，RRF 融合应稳定排在首位
        List<MemoryRecallHitVO> hybridBoth = retriever.recall(1L, "青铜玉佩", List.of(), 5);
        assertFalse(hybridBoth.isEmpty());
        assertEquals("foreshadowing", hybridBoth.getFirst().getSourceType());
        assertEquals("201", hybridBoth.getFirst().getSourceId());
    }

    @Test
    void shouldIsolateWorksAndCleanDeletedVectors() {
        EmbeddingProvider embedder = semanticStubEmbedder();
        ScribeMemoryVectorIndexer indexer = new ScribeMemoryVectorIndexer(
                providerOf(embedder), providerOf(vectorStore), properties,
                loreMapper, chapterMemoryMapper, foreshadowingMapper, entityStateMapper, chapterMapper);

        ScribeChapter work1Chapter = new ScribeChapter();
        work1Chapter.setId(11L);
        work1Chapter.setWorkId(1L);
        work1Chapter.setTitle("A书第一章");
        work1Chapter.setContent("沈砚命悬一线，捏碎遁符脱身。");
        indexer.indexChapter(work1Chapter);

        ScribeChapter work2Chapter = new ScribeChapter();
        work2Chapter.setId(22L);
        work2Chapter.setWorkId(2L);
        work2Chapter.setTitle("B书第一章");
        work2Chapter.setContent("青铜玉佩碎裂后灵力尽失。");
        indexer.indexChapter(work2Chapter);

        HybridRagScribeMemoryRetriever retriever = new HybridRagScribeMemoryRetriever(
                keywordRetriever, providerOf(embedder), providerOf(vectorStore), properties);

        // 在作品 1 中查询作品 2 的语义内容，绝不能串书
        List<MemoryRecallHitVO> crossBook = retriever.recall(1L, "青铜玉佩碎了还能用吗", List.of(), 5);
        assertTrue(crossBook.stream().noneMatch(h -> "22".equals(h.getSourceId())), "不同作品间向量必须物理隔离");

        // 删除作品 1 的章节向量后不再被召回（无幽灵向量）
        indexer.deleteChapter(1L, 11L);
        List<MemoryRecallHitVO> afterDelete = retriever.recall(1L, "主角差点丧命怎么逃脱", List.of(), 5);
        assertTrue(afterDelete.isEmpty(), "删除章节后不应再召回旧向量");
    }

    @Test
    void shouldGracefullyDegradeToKeywordWhenVectorStoreThrows() {
        ScribeForeshadowing fs = new ScribeForeshadowing();
        fs.setId(301L);
        fs.setWorkId(1L);
        fs.setTitle("断刀刻痕");
        fs.setDetail("断刀背面的刻痕是师父留下的暗记。");
        fs.setStatus("open");
        when(foreshadowingMapper.selectList(any())).thenReturn(List.of(fs));

        EmbeddingProvider brokenEmbedder = mock(EmbeddingProvider.class);
        when(brokenEmbedder.embed(any())).thenThrow(new RuntimeException("Embedding service 503"));

        HybridRagScribeMemoryRetriever retriever = new HybridRagScribeMemoryRetriever(
                keywordRetriever, providerOf(brokenEmbedder), providerOf(vectorStore), properties);

        List<MemoryRecallHitVO> hits = retriever.recall(1L, "断刀刻痕", List.of(), 5);
        assertEquals(1, hits.size(), "向量路异常时必须无损降级返回 keyword 结果");
        assertEquals("301", hits.getFirst().getSourceId());
    }

    @Test
    void offlineBenchmarkKeywordVsHybridRag() {
        EmbeddingProvider embedder = semanticStubEmbedder();
        ScribeMemoryVectorIndexer indexer = new ScribeMemoryVectorIndexer(
                providerOf(embedder), providerOf(vectorStore), properties,
                loreMapper, chapterMemoryMapper, foreshadowingMapper, entityStateMapper, chapterMapper);

        ScribeChapter ch1 = new ScribeChapter();
        ch1.setId(1L);
        ch1.setWorkId(9L);
        ch1.setTitle("第1章 绝境脱身");
        ch1.setContent("沈砚命悬一线，咬破指尖捏碎遁符借阵光自幽谷脱身。");

        ScribeChapter ch2 = new ScribeChapter();
        ch2.setId(2L);
        ch2.setWorkId(9L);
        ch2.setTitle("第8章 雷劫碎玉");
        ch2.setContent("青铜玉佩替沈砚硬扛三道紫霄天雷，当场化作齑粉。");

        ScribeChapter ch3 = new ScribeChapter();
        ch3.setId(3L);
        ch3.setWorkId(9L);
        ch3.setTitle("第14章 寒毒发作");
        ch3.setContent("沈砚经脉冻结、真气滞涩，三日之内无法施展任何灵诀。");

        when(chapterMapper.selectList(any())).thenReturn(List.of(ch1, ch2, ch3));
        indexer.indexChapter(ch1);
        indexer.indexChapter(ch2);
        indexer.indexChapter(ch3);

        HybridRagScribeMemoryRetriever hybrid = new HybridRagScribeMemoryRetriever(
                keywordRetriever, providerOf(embedder), providerOf(vectorStore), properties);

        // 评测集：混合语义同义改写 + 精确词
        List<Map.Entry<String, String>> evalSet = List.of(
                Map.entry("主角第一次差点丧命是怎么逃脱的", "1"),
                Map.entry("护身玉佩是不是早就毁掉了", "2"),
                Map.entry("主角现在为什么放不出法术", "3"),
                Map.entry("紫霄天雷", "2")
        );

        double kwRecall5 = computeRecallAtK(keywordRetriever, 9L, evalSet, 5);
        double hybridRecall5 = computeRecallAtK(hybrid, 9L, evalSet, 5);
        double kwMrr = computeMrr(keywordRetriever, 9L, evalSet, 5);
        double hybridMrr = computeMrr(hybrid, 9L, evalSet, 5);

        assertTrue(hybridRecall5 > kwRecall5,
                String.format("混合 RAG Recall@5 (%.2f) 应显著高于纯关键词 (%.2f)", hybridRecall5, kwRecall5));
        assertTrue(hybridMrr > kwMrr,
                String.format("混合 RAG MRR (%.2f) 应显著高于纯关键词 (%.2f)", hybridMrr, kwMrr));
    }

    private static double computeRecallAtK(ScribeMemoryRetriever retriever,
                                           Long workId,
                                           List<Map.Entry<String, String>> evalSet,
                                           int k) {
        int hit = 0;
        for (Map.Entry<String, String> q : evalSet) {
            List<MemoryRecallHitVO> results = retriever.recall(workId, q.getKey(), List.of(), k);
            if (results.stream().anyMatch(r -> q.getValue().equals(r.getSourceId()))) {
                hit++;
            }
        }
        return (double) hit / evalSet.size();
    }

    private static double computeMrr(ScribeMemoryRetriever retriever,
                                     Long workId,
                                     List<Map.Entry<String, String>> evalSet,
                                     int k) {
        double rrSum = 0.0;
        for (Map.Entry<String, String> q : evalSet) {
            List<MemoryRecallHitVO> results = retriever.recall(workId, q.getKey(), List.of(), k);
            for (int i = 0; i < results.size(); i++) {
                if (q.getValue().equals(results.get(i).getSourceId())) {
                    rrSum += 1.0 / (i + 1);
                    break;
                }
            }
        }
        return rrSum / evalSet.size();
    }

    /**
     * 语义概念桩 Embedding：把 3 类小说语义主题映射到 3 维正交向量，模拟真实 Embedding 对同义改写的语义聚类能力
     */
    private static EmbeddingProvider semanticStubEmbedder() {
        return new EmbeddingProvider() {
            @Override
            public String code() {
                return "stub-semantic-3d";
            }

            @Override
            public List<float[]> embed(List<String> texts) {
                List<float[]> out = new ArrayList<>(texts.size());
                for (String t : texts) {
                    float escape = containsAny(t, "命悬一线", "遁符", "脱身", "丧命", "逃脱", "绝境") ? 1.0f : 0.0f;
                    float jade = containsAny(t, "玉佩", "碎裂", "齑粉", "毁掉", "天雷", "雷劫") ? 1.0f : 0.0f;
                    float sealed = containsAny(t, "经脉冻结", "真气滞涩", "灵诀", "放不出法术", "寒毒") ? 1.0f : 0.0f;
                    float norm = (float) Math.sqrt(escape * escape + jade * jade + sealed * sealed);
                    if (norm == 0f) {
                        out.add(new float[]{0f, 0f, 0f});
                    } else {
                        out.add(new float[]{escape / norm, jade / norm, sealed / norm});
                    }
                }
                return out;
            }

            @Override
            public int dimension() {
                return 3;
            }
        };
    }

    private static boolean containsAny(String text, String... words) {
        if (text == null) {
            return false;
        }
        for (String w : words) {
            if (text.contains(w)) {
                return true;
            }
        }
        return false;
    }

    private static <T> ObjectProvider<T> providerOf(T instance) {
        return new ObjectProvider<>() {
            @Override
            public T getObject(Object... args) {
                return instance;
            }

            @Override
            public T getIfAvailable() {
                return instance;
            }

            @Override
            public T getIfUnique() {
                return instance;
            }

            @Override
            public T getObject() {
                return instance;
            }
        };
    }

    /**
     * 内存版 VectorStore（按 kbCode 分区隔离 + 余弦归一化得分），用于离线单测与基准评测
     */
    private static final class InMemoryVectorStore implements VectorStore {
        private final Map<String, VectorRecord> store = new LinkedHashMap<>();

        @Override
        public void upsert(List<VectorChunk> chunks, List<float[]> embeddings) {
            for (int i = 0; i < chunks.size(); i++) {
                VectorChunk c = chunks.get(i);
                String pk = c.kbCode() + ":" + c.docId() + ":" + c.chunkIndex();
                Map<String, Object> scalars = Map.of(
                        "kb_code", c.kbCode(),
                        "doc_id", c.docId(),
                        "chunk_index", (long) c.chunkIndex());
                store.put(pk, new VectorRecord(pk, embeddings.get(i), c.content(), scalars, c.metadata()));
            }
        }

        @Override
        public List<VectorChunk> search(String kbCode, float[] queryVector, int topK) {
            return List.of();
        }

        @Override
        public void deleteByDoc(String kbCode, String docId) {
            store.entrySet().removeIf(e ->
                    kbCode.equals(e.getValue().scalars().get("kb_code"))
                            && docId.equals(e.getValue().scalars().get("doc_id")));
        }

        @Override
        public void upsert(String collection, List<VectorRecord> records) {
            for (VectorRecord r : records) {
                store.put(r.pk(), r);
            }
        }

        @Override
        public List<VectorMatch> search(VectorQuery query) {
            List<VectorMatch> matches = new ArrayList<>();
            for (VectorRecord r : store.values()) {
                if (query.partition() != null && !query.partition().equals(r.scalars().get("kb_code"))) {
                    continue;
                }
                double cos = cosine(query.vector(), r.vector());
                double normScore = (cos + 1.0) / 2.0;
                if (query.minScore() > 0 && normScore < query.minScore()) {
                    continue;
                }
                matches.add(new VectorMatch(r.pk(), r.content(), normScore, r.scalars(), r.metadata()));
            }
            return matches.stream()
                    .sorted(Comparator.comparingDouble(VectorMatch::score).reversed())
                    .limit(query.topK())
                    .toList();
        }

        @Override
        public void delete(String collection, String filterExpr) {
            store.clear();
        }

        private static double cosine(float[] a, float[] b) {
            if (a == null || b == null || a.length != b.length) {
                return -1.0;
            }
            double dot = 0.0;
            double na = 0.0;
            double nb = 0.0;
            for (int i = 0; i < a.length; i++) {
                dot += a[i] * b[i];
                na += a[i] * a[i];
                nb += b[i] * b[i];
            }
            if (na == 0.0 || nb == 0.0) {
                return -1.0;
            }
            return dot / (Math.sqrt(na) * Math.sqrt(nb));
        }
    }
}
