package com.nebula.scribe.memory;

import com.nebula.common.ai.rag.EmbeddingProvider;
import com.nebula.common.ai.rag.VectorMatch;
import com.nebula.common.ai.rag.VectorQuery;
import com.nebula.common.ai.rag.VectorStore;
import com.nebula.common.ai.rag.milvus.MilvusCollections;
import com.nebula.scribe.vo.MemoryRecallHitVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 作品长期记忆混合 RAG 检索引擎（L3 V2）
 * 1. 双路召回：结合 {@code nebula-sdk-ai-rag} 的 Milvus 向量语义检索 + {@link KeywordScribeMemoryRetriever} 的实体/关键词精确检索
 * 2. 使用 RRF（Reciprocal Rank Fusion）融合双路排序并按 {@code sourceType:sourceId} 去重，兼顾隐晦语义召回与专有名词精度
 * 3. 当底层 Embedding 或 Milvus 未启用或运行时故障时，自动无损降级回 {@code keyword} 模式
 *
 * @author nebula
 */
@Slf4j
public class HybridRagScribeMemoryRetriever implements ScribeMemoryRetriever {

    private static final int MAX_SNIPPET_LEN = 260;

    private final KeywordScribeMemoryRetriever keywordRetriever;
    private final ObjectProvider<EmbeddingProvider> embeddingProvider;
    private final ObjectProvider<VectorStore> vectorStore;
    private final ScribeMemoryRagProperties properties;

    public HybridRagScribeMemoryRetriever(KeywordScribeMemoryRetriever keywordRetriever,
                                          ObjectProvider<EmbeddingProvider> embeddingProvider,
                                          ObjectProvider<VectorStore> vectorStore,
                                          ScribeMemoryRagProperties properties) {
        this.keywordRetriever = keywordRetriever;
        this.embeddingProvider = embeddingProvider;
        this.vectorStore = vectorStore;
        this.properties = properties;
    }

    /**
     * 判断向量语义路是否已就绪
     *
     * @return true 表示走混合 RAG，false 表示当前降级为纯关键词检索
     */
    public boolean isVectorReady() {
        return properties.isEnabled()
                && embeddingProvider.getIfAvailable() != null
                && vectorStore.getIfAvailable() != null;
    }

    @Override
    public String retrieverType() {
        return isVectorReady() ? "hybrid_rag" : keywordRetriever.retrieverType();
    }

    @Override
    public List<MemoryRecallHitVO> recall(Long workId, String query, List<Long> focusLoreIds, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 30));
        int candidateLimit = Math.min(30, Math.max(safeLimit * 2, 12));

        // 1. 始终运行关键词/实体路（保底专有名词与 focusLoreIds 精确命中）
        List<MemoryRecallHitVO> keywordHits = keywordRetriever.recall(workId, query, focusLoreIds, candidateLimit);

        // 2. 若向量路未就绪或无自然语言查询词，直接返回关键词路结果
        if (!isVectorReady() || !StringUtils.hasText(query)) {
            return keywordHits.size() <= safeLimit ? keywordHits : keywordHits.subList(0, safeLimit);
        }

        // 3. 执行 Milvus 向量语义路（按 workId 分区隔离）
        List<MemoryRecallHitVO> vectorHits = recallByVector(workId, query.trim(), candidateLimit);
        if (vectorHits.isEmpty()) {
            return keywordHits.size() <= safeLimit ? keywordHits : keywordHits.subList(0, safeLimit);
        }

        // 4. RRF（Reciprocal Rank Fusion）双路融合排序
        return fuseWithRrf(vectorHits, keywordHits, safeLimit);
    }

    /**
     * 向量语义召回（任何异常均降级返回空列表，不阻断主检索）
     */
    private List<MemoryRecallHitVO> recallByVector(Long workId, String query, int topK) {
        EmbeddingProvider embedder = embeddingProvider.getIfAvailable();
        VectorStore store = vectorStore.getIfAvailable();
        if (embedder == null || store == null) {
            return List.of();
        }
        try {
            List<float[]> vectors = embedder.embed(List.of(query));
            if (vectors == null || vectors.isEmpty() || vectors.getFirst() == null) {
                return List.of();
            }
            VectorQuery vq = new VectorQuery(
                    MilvusCollections.KB,
                    ScribeMemoryVectorIndexer.kbCode(workId),
                    vectors.getFirst(),
                    topK,
                    null,
                    properties.getMinScore());
            List<VectorMatch> matches = store.search(vq);
            if (matches == null || matches.isEmpty()) {
                return List.of();
            }

            // 同一来源文档可能命中多个切片，仅保留向量分最高的切片代表该来源参与 RRF
            Map<String, MemoryRecallHitVO> dedup = new LinkedHashMap<>();
            for (VectorMatch match : matches) {
                MemoryRecallHitVO hit = toHit(match);
                if (hit == null) {
                    continue;
                }
                String key = hitKey(hit);
                MemoryRecallHitVO existing = dedup.get(key);
                if (existing == null || hit.getScore() > existing.getScore()) {
                    dedup.put(key, hit);
                }
            }
            return new ArrayList<>(dedup.values());
        } catch (Exception e) {
            log.warn("L3 向量语义召回异常，自动降级为 keyword 模式, workId={}, err={}", workId, e.getMessage());
            return List.of();
        }
    }

    /**
     * 使用 RRF 公式融合向量路与关键词路候选列表
     */
    private List<MemoryRecallHitVO> fuseWithRrf(List<MemoryRecallHitVO> vectorHits,
                                                List<MemoryRecallHitVO> keywordHits,
                                                int limit) {
        int k = Math.max(1, properties.getRrfK());
        double vecW = Math.max(0.0, properties.getVectorWeight());
        double kwW = Math.max(0.0, properties.getKeywordWeight());

        Map<String, FusedCandidate> fused = new LinkedHashMap<>();

        for (int i = 0; i < vectorHits.size(); i++) {
            MemoryRecallHitVO hit = vectorHits.get(i);
            String key = hitKey(hit);
            double rrf = vecW / (k + i + 1);
            FusedCandidate cand = fused.computeIfAbsent(key, ignored -> new FusedCandidate(hit));
            cand.rrfScore += rrf;
            cand.terms.add("semantic_rag");
            // 语义召回的切片通常更贴合自然语言意图，若命中片段非空则优先展示
            if (StringUtils.hasText(hit.getSnippet())) {
                cand.bestSnippet = hit.getSnippet();
            }
        }

        for (int i = 0; i < keywordHits.size(); i++) {
            MemoryRecallHitVO hit = keywordHits.get(i);
            String key = hitKey(hit);
            double rrf = kwW / (k + i + 1);
            FusedCandidate cand = fused.computeIfAbsent(key, ignored -> new FusedCandidate(hit));
            cand.rrfScore += rrf;
            if (hit.getMatchedTerms() != null) {
                cand.terms.addAll(hit.getMatchedTerms());
            }
            if (!StringUtils.hasText(cand.bestSnippet) && StringUtils.hasText(hit.getSnippet())) {
                cand.bestSnippet = hit.getSnippet();
            }
            if (!StringUtils.hasText(cand.title) && StringUtils.hasText(hit.getTitle())) {
                cand.title = hit.getTitle();
            }
        }

        // 将 RRF 分数放大 100 倍保留两位小数，便于阅读与前端展示
        return fused.values().stream()
                .sorted(Comparator.comparingDouble((FusedCandidate c) -> c.rrfScore).reversed())
                .limit(limit)
                .map(c -> {
                    MemoryRecallHitVO vo = new MemoryRecallHitVO();
                    vo.setSourceType(c.sourceType);
                    vo.setSourceId(c.sourceId);
                    vo.setTitle(c.title);
                    vo.setSnippet(c.bestSnippet);
                    vo.setScore(Math.round(c.rrfScore * 10000.0) / 100.0);
                    vo.setMatchedTerms(new ArrayList<>(c.terms));
                    return vo;
                })
                .toList();
    }

    /**
     * 将 Milvus VectorMatch 还原为统一的 MemoryRecallHitVO
     */
    private MemoryRecallHitVO toHit(VectorMatch match) {
        if (match == null) {
            return null;
        }
        String docId = extractDocId(match);
        String sourceType = "chapter_excerpt";
        String sourceId = match.pk() != null ? match.pk() : "";
        if (StringUtils.hasText(docId)) {
            int sep = docId.indexOf(':');
            if (sep > 0 && sep < docId.length() - 1) {
                sourceType = docId.substring(0, sep);
                sourceId = docId.substring(sep + 1);
            }
        }

        String rawContent = match.content() != null ? match.content() : "";
        String title = sourceType + " #" + sourceId;
        String snippet = rawContent;
        if (rawContent.startsWith(ScribeMemoryVectorIndexer.TITLE_PREFIX)) {
            int nl = rawContent.indexOf('\n');
            if (nl > 0) {
                title = rawContent.substring(ScribeMemoryVectorIndexer.TITLE_PREFIX.length(), nl).trim();
                snippet = rawContent.substring(nl + 1).trim();
            } else {
                title = rawContent.substring(ScribeMemoryVectorIndexer.TITLE_PREFIX.length()).trim();
                snippet = "";
            }
        } else if (match.metadata() != null && match.metadata().get("title") != null) {
            title = String.valueOf(match.metadata().get("title"));
        }

        MemoryRecallHitVO vo = new MemoryRecallHitVO();
        vo.setSourceType(sourceType);
        vo.setSourceId(sourceId);
        vo.setTitle(title);
        vo.setSnippet(truncate(snippet));
        vo.setScore(Math.round(match.score() * 1000.0) / 1000.0);
        vo.setMatchedTerms(List.of("semantic_rag"));
        return vo;
    }

    private static String extractDocId(VectorMatch match) {
        if (match.scalars() != null && match.scalars().get("doc_id") != null) {
            return String.valueOf(match.scalars().get("doc_id"));
        }
        if (match.metadata() != null && match.metadata().get("sourceType") != null
                && match.metadata().get("sourceId") != null) {
            return match.metadata().get("sourceType") + ":" + match.metadata().get("sourceId");
        }
        // 兜底从 pk 格式 "{kbCode}:{docId}:{chunkIndex}" 解析
        if (StringUtils.hasText(match.pk())) {
            String pk = match.pk();
            int lastColon = pk.lastIndexOf(':');
            if (lastColon > 0) {
                String withoutIdx = pk.substring(0, lastColon);
                // 跳过 "scribe:work:{workId}:" 前缀
                if (withoutIdx.startsWith("scribe:work:")) {
                    int thirdColon = withoutIdx.indexOf(':', "scribe:work:".length());
                    if (thirdColon > 0 && thirdColon < withoutIdx.length() - 1) {
                        return withoutIdx.substring(thirdColon + 1);
                    }
                }
            }
        }
        return null;
    }

    private static String hitKey(MemoryRecallHitVO hit) {
        return (hit.getSourceType() != null ? hit.getSourceType() : "") + ":"
                + (hit.getSourceId() != null ? hit.getSourceId() : "");
    }

    private static String truncate(String text) {
        if (text == null) {
            return "";
        }
        String clean = text.replaceAll("\\s+", " ").trim();
        if (clean.length() <= MAX_SNIPPET_LEN) {
            return clean;
        }
        return clean.substring(0, MAX_SNIPPET_LEN) + "…";
    }

    private static final class FusedCandidate {
        final String sourceType;
        final String sourceId;
        String title;
        String bestSnippet;
        double rrfScore = 0.0;
        final Set<String> terms = new LinkedHashSet<>();

        FusedCandidate(MemoryRecallHitVO seed) {
            this.sourceType = seed.getSourceType();
            this.sourceId = seed.getSourceId();
            this.title = seed.getTitle();
            this.bestSnippet = seed.getSnippet();
        }
    }
}
