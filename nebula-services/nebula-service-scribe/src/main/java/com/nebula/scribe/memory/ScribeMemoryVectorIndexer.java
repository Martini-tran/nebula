package com.nebula.scribe.memory;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.nebula.common.ai.rag.EmbeddingProvider;
import com.nebula.common.ai.rag.VectorChunk;
import com.nebula.common.ai.rag.VectorStore;
import com.nebula.scribe.entity.ScribeChapter;
import com.nebula.scribe.entity.ScribeChapterMemory;
import com.nebula.scribe.entity.ScribeEntityState;
import com.nebula.scribe.entity.ScribeForeshadowing;
import com.nebula.scribe.entity.ScribeLoreEntry;
import com.nebula.scribe.entity.ScribeWork;
import com.nebula.scribe.enums.WorkType;
import com.nebula.scribe.mapper.ScribeChapterMapper;
import com.nebula.scribe.mapper.ScribeChapterMemoryMapper;
import com.nebula.scribe.mapper.ScribeEntityStateMapper;
import com.nebula.scribe.mapper.ScribeForeshadowingMapper;
import com.nebula.scribe.mapper.ScribeLoreEntryMapper;
import com.nebula.scribe.mapper.ScribeWorkMapper;
import com.nebula.scribe.util.JsonLists;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 写作台作品记忆向量索引同步器（基于 {@code nebula-sdk-ai-rag}）
 * 1. 以 MySQL 为真相源，将章节正文、单章记忆卡、设定条目、伏笔账本与实体状态快照切块并向量化写入 Milvus（{@code nebula_kb}）
 * 2. 以 {@code kbCode = "scribe:work:{workId}"} 做物理分区隔离，杜绝跨作品串书；以 {@code docId = "{sourceType}:{sourceId}"} 幂等更新/清理
 * 3. 任何向量库或 Embedding 异常仅记录告警，绝不阻塞或回滚主业务写库
 *
 * @author nebula
 */
@Slf4j
public class ScribeMemoryVectorIndexer {

    /**
     * 向量副本中标题前缀标记（用于在召回时无回查直接解析标题与正文片段）
     */
    public static final String TITLE_PREFIX = "[TITLE] ";

    private final ObjectProvider<EmbeddingProvider> embeddingProvider;
    private final ObjectProvider<VectorStore> vectorStore;
    private final ScribeMemoryRagProperties properties;
    private final ScribeLoreEntryMapper loreMapper;
    private final ScribeChapterMemoryMapper chapterMemoryMapper;
    private final ScribeForeshadowingMapper foreshadowingMapper;
    private final ScribeEntityStateMapper entityStateMapper;
    private final ScribeChapterMapper chapterMapper;

    @Autowired(required = false)
    private ScribeWorkMapper workMapper;

    public ScribeMemoryVectorIndexer(ObjectProvider<EmbeddingProvider> embeddingProvider,
                                     ObjectProvider<VectorStore> vectorStore,
                                     ScribeMemoryRagProperties properties,
                                     ScribeLoreEntryMapper loreMapper,
                                     ScribeChapterMemoryMapper chapterMemoryMapper,
                                     ScribeForeshadowingMapper foreshadowingMapper,
                                     ScribeEntityStateMapper entityStateMapper,
                                     ScribeChapterMapper chapterMapper) {
        this.embeddingProvider = embeddingProvider;
        this.vectorStore = vectorStore;
        this.properties = properties;
        this.loreMapper = loreMapper;
        this.chapterMemoryMapper = chapterMemoryMapper;
        this.foreshadowingMapper = foreshadowingMapper;
        this.entityStateMapper = entityStateMapper;
        this.chapterMapper = chapterMapper;
    }

    /**
     * 构造作品级向量分区命名空间（防跨作品串书）
     *
     * @param workId 作品ID
     * @return kbCode 分区键
     */
    public static String kbCode(Long workId) {
        return "scribe:work:" + workId;
    }

    /**
     * 构造来源级文档唯一标识
     *
     * @param sourceType 来源类型
     * @param sourceId   来源主键
     * @return docId
     */
    public static String docId(String sourceType, Object sourceId) {
        return sourceType + ":" + sourceId;
    }

    /**
     * 判断底层向量索引链路是否就绪（开启配置且 EmbeddingProvider + VectorStore 均已装配）
     *
     * @return 是否可用
     */
    public boolean isAvailable() {
        return properties.isEnabled()
                && embeddingProvider.getIfAvailable() != null
                && vectorStore.getIfAvailable() != null;
    }

    /**
     * 同步索引单章正文（自动按作品形态选择散文窗口切块或剧本场次切块）
     */
    public int indexChapter(ScribeChapter chapter) {
        if (chapter == null || chapter.getWorkId() == null || chapter.getId() == null) {
            return 0;
        }
        return indexChapter(chapter, resolveWorkType(chapter.getWorkId()));
    }

    /**
     * 按指定作品形态同步索引单章正文
     */
    public int indexChapter(ScribeChapter chapter, WorkType workType) {
        if (chapter == null || chapter.getWorkId() == null || chapter.getId() == null) {
            return 0;
        }
        String title = (workType != null && workType.isStructuredScript() ? "场次细节 · " : "原文细节 · ")
                + safe(chapter.getTitle());
        if (!StringUtils.hasText(chapter.getContent())) {
            deleteDoc(chapter.getWorkId(), "chapter_excerpt", chapter.getId());
            return 0;
        }
        return upsertDocument(chapter.getWorkId(), "chapter_excerpt", chapter.getId(), title, chapter.getContent(), workType);
    }

    /**
     * 删除章节正文及关联单章记忆卡向量
     */
    public void deleteChapter(Long workId, Long chapterId) {
        deleteDoc(workId, "chapter_excerpt", chapterId);
        deleteDoc(workId, "chapter_memory", chapterId);
    }

    /**
     * 同步索引单章记忆卡
     */
    public int indexChapterMemory(ScribeChapterMemory mem, String chapterTitle) {
        if (mem == null || mem.getWorkId() == null || mem.getChapterId() == null) {
            return 0;
        }
        String title = "单章记忆 · " + (StringUtils.hasText(chapterTitle) ? chapterTitle : ("章节 #" + mem.getChapterId()));
        String body = joinNonBlank("\n",
                mem.getSummary(),
                joinList("关键事件：", JsonLists.read(mem.getKeyEvents())),
                StringUtils.hasText(mem.getEndingHook()) ? ("章尾钩子：" + mem.getEndingHook()) : null);
        return upsertDocument(mem.getWorkId(), "chapter_memory", mem.getChapterId(), title, body);
    }

    /**
     * 同步索引设定条目
     */
    public int indexLore(ScribeLoreEntry lore) {
        if (lore == null || lore.getWorkId() == null || lore.getId() == null) {
            return 0;
        }
        String title = "设定 · " + safe(lore.getName());
        String body = joinNonBlank("\n",
                joinList("别名：", JsonLists.read(lore.getAliases())),
                lore.getSummary(),
                lore.getDetail());
        return upsertDocument(lore.getWorkId(), "lore", lore.getId(), title, body);
    }

    /**
     * 删除设定条目及关联状态快照向量
     */
    public void deleteLore(Long workId, Long loreId) {
        deleteDoc(workId, "lore", loreId);
        deleteDoc(workId, "entity_state", loreId);
    }

    /**
     * 同步索引伏笔记录
     */
    public int indexForeshadowing(ScribeForeshadowing fs) {
        if (fs == null || fs.getWorkId() == null || fs.getId() == null) {
            return 0;
        }
        String title = "伏笔 · " + safe(fs.getTitle());
        String body = joinNonBlank("\n",
                fs.getDetail(),
                StringUtils.hasText(fs.getPayoffHint()) ? ("回收提示：" + fs.getPayoffHint()) : null,
                StringUtils.hasText(fs.getStatus()) ? ("状态：" + fs.getStatus()) : null);
        return upsertDocument(fs.getWorkId(), "foreshadowing", fs.getId(), title, body);
    }

    /**
     * 删除伏笔向量
     */
    public void deleteForeshadowing(Long workId, Long foreshadowingId) {
        deleteDoc(workId, "foreshadowing", foreshadowingId);
    }

    /**
     * 同步索引实体状态快照
     */
    public int indexEntityState(ScribeEntityState state, String loreName) {
        if (state == null || state.getWorkId() == null || state.getLoreEntryId() == null) {
            return 0;
        }
        String name = StringUtils.hasText(loreName) ? loreName : ("设定 #" + state.getLoreEntryId());
        String title = "状态快照 · " + name;
        String body = joinNonBlank("\n",
                state.getStatusSummary(),
                StringUtils.hasText(state.getCurrentLocation()) ? ("位置：" + state.getCurrentLocation()) : null,
                joinList("持有：", JsonLists.read(state.getPossessions())),
                StringUtils.hasText(state.getActiveGoals()) ? ("目标：" + state.getActiveGoals()) : null,
                StringUtils.hasText(state.getSecretKnowledge()) ? ("情报边界：" + state.getSecretKnowledge()) : null);
        return upsertDocument(state.getWorkId(), "entity_state", state.getLoreEntryId(), title, body);
    }

    /**
     * 删除实体状态快照向量
     */
    public void deleteEntityState(Long workId, Long loreEntryId) {
        deleteDoc(workId, "entity_state", loreEntryId);
    }

    /**
     * 全量重建单部作品的全部向量索引（用于存量作品回填或切换 Embedding 模型后重建）
     *
     * @param workId 作品ID
     * @return 重建统计结果
     */
    public Map<String, Object> reindexWork(Long workId) {
        long start = System.currentTimeMillis();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("workId", workId);
        result.put("available", isAvailable());
        if (!isAvailable()) {
            result.put("indexedDocs", 0);
            result.put("indexedChunks", 0);
            result.put("elapsedMs", System.currentTimeMillis() - start);
            result.put("message", "向量检索未启用或未就绪（需开启 nebula.ai.embedding.enabled 与 nebula.ai.milvus.enabled），当前使用 keyword 降级模式");
            return result;
        }

        int docs = 0;
        int chunks = 0;

        List<ScribeLoreEntry> lores = loreMapper.selectList(
                new LambdaQueryWrapper<ScribeLoreEntry>().eq(ScribeLoreEntry::getWorkId, workId));
        Map<Long, String> loreNames = new HashMap<>(lores.size());
        for (ScribeLoreEntry lore : lores) {
            loreNames.put(lore.getId(), lore.getName());
            int c = indexLore(lore);
            if (c > 0) {
                docs++;
                chunks += c;
            }
        }

        WorkType workType = resolveWorkType(workId);
        List<ScribeChapter> chapters = chapterMapper.selectList(
                new LambdaQueryWrapper<ScribeChapter>()
                        .eq(ScribeChapter::getWorkId, workId)
                        .orderByAsc(ScribeChapter::getSortOrder));
        Map<Long, String> chapterTitles = new HashMap<>(chapters.size());
        for (ScribeChapter ch : chapters) {
            chapterTitles.put(ch.getId(), ch.getTitle());
            int c = indexChapter(ch, workType);
            if (c > 0) {
                docs++;
                chunks += c;
            }
        }

        List<ScribeChapterMemory> memories = chapterMemoryMapper.selectList(
                new LambdaQueryWrapper<ScribeChapterMemory>().eq(ScribeChapterMemory::getWorkId, workId));
        for (ScribeChapterMemory mem : memories) {
            int c = indexChapterMemory(mem, chapterTitles.get(mem.getChapterId()));
            if (c > 0) {
                docs++;
                chunks += c;
            }
        }

        List<ScribeForeshadowing> shadows = foreshadowingMapper.selectList(
                new LambdaQueryWrapper<ScribeForeshadowing>().eq(ScribeForeshadowing::getWorkId, workId));
        for (ScribeForeshadowing fs : shadows) {
            int c = indexForeshadowing(fs);
            if (c > 0) {
                docs++;
                chunks += c;
            }
        }

        List<ScribeEntityState> states = entityStateMapper.selectList(
                new LambdaQueryWrapper<ScribeEntityState>().eq(ScribeEntityState::getWorkId, workId));
        for (ScribeEntityState st : states) {
            int c = indexEntityState(st, loreNames.get(st.getLoreEntryId()));
            if (c > 0) {
                docs++;
                chunks += c;
            }
        }

        long elapsed = System.currentTimeMillis() - start;
        result.put("indexedDocs", docs);
        result.put("indexedChunks", chunks);
        result.put("elapsedMs", elapsed);
        result.put("message", "作品向量索引重建完成");
        log.info("作品向量索引全量重建完成, workId={}, docs={}, chunks={}, elapsedMs={}", workId, docs, chunks, elapsed);
        return result;
    }

    /**
     * 对单个来源文档先清理旧切片再切块向量化写入
     */
    private int upsertDocument(Long workId, String sourceType, Object sourceId, String title, String text) {
        return upsertDocument(workId, sourceType, sourceId, title, text, WorkType.NOVEL);
    }

    /**
     * 对单个来源文档先清理旧切片再按作品形态切块向量化写入
     */
    private int upsertDocument(Long workId,
                               String sourceType,
                               Object sourceId,
                               String title,
                               String text,
                               WorkType workType) {
        if (!isAvailable() || workId == null || sourceId == null) {
            return 0;
        }
        String kb = kbCode(workId);
        String doc = docId(sourceType, sourceId);
        if (!StringUtils.hasText(text)) {
            deleteDoc(workId, sourceType, sourceId);
            return 0;
        }
        EmbeddingProvider embedder = embeddingProvider.getIfAvailable();
        VectorStore store = vectorStore.getIfAvailable();
        if (embedder == null || store == null) {
            return 0;
        }
        try {
            List<String> pieces = ScribeChunkingStrategy.chunk(
                    workType, text.trim(), properties.getChunkWindow(), properties.getChunkOverlap());
            if (pieces.isEmpty()) {
                store.deleteByDoc(kb, doc);
                return 0;
            }
            List<String> formattedTexts = new ArrayList<>(pieces.size());
            List<VectorChunk> chunks = new ArrayList<>(pieces.size());
            for (int i = 0; i < pieces.size(); i++) {
                String payload = TITLE_PREFIX + safe(title) + "\n" + pieces.get(i);
                formattedTexts.add(payload);
                Map<String, Object> meta = new LinkedHashMap<>();
                meta.put("workId", workId);
                meta.put("sourceType", sourceType);
                meta.put("sourceId", String.valueOf(sourceId));
                meta.put("title", safe(title));
                chunks.add(new VectorChunk(kb, doc, i, payload, 0.0, meta));
            }
            List<float[]> vectors = embedder.embed(formattedTexts);
            if (vectors == null || vectors.size() != chunks.size()) {
                log.warn("向量化返回数量与切片数不一致，跳过写入, workId={}, docId={}", workId, doc);
                return 0;
            }
            // 先删旧切片防文档变短残留幽灵切片，再写入新切片
            store.deleteByDoc(kb, doc);
            store.upsert(chunks, vectors);
            return chunks.size();
        } catch (Exception e) {
            log.warn("写作台向量索引写入失败（已忽略，不影响主业务）, workId={}, docId={}, err={}", workId, doc, e.getMessage());
            return 0;
        }
    }

    /**
     * 按作品分区与来源文档ID删除旧向量
     */
    private void deleteDoc(Long workId, String sourceType, Object sourceId) {
        if (!isAvailable() || workId == null || sourceId == null) {
            return;
        }
        VectorStore store = vectorStore.getIfAvailable();
        if (store == null) {
            return;
        }
        String kb = kbCode(workId);
        String doc = docId(sourceType, sourceId);
        try {
            store.deleteByDoc(kb, doc);
        } catch (Exception e) {
            log.warn("写作台向量索引删除失败（已忽略）, workId={}, docId={}, err={}", workId, doc, e.getMessage());
        }
    }

    private WorkType resolveWorkType(Long workId) {
        if (workMapper == null || workId == null) {
            return WorkType.NOVEL;
        }
        try {
            ScribeWork work = workMapper.selectById(workId);
            return work != null ? WorkType.ofOrDefault(work.getWorkType()) : WorkType.NOVEL;
        } catch (Exception e) {
            return WorkType.NOVEL;
        }
    }

    private static String joinNonBlank(String delimiter, String... parts) {
        List<String> list = new ArrayList<>();
        for (String p : parts) {
            if (StringUtils.hasText(p)) {
                list.add(p.trim());
            }
        }
        return String.join(delimiter, list);
    }

    private static String joinList(String prefix, List<String> items) {
        if (items == null || items.isEmpty()) {
            return null;
        }
        return prefix + String.join("、", items);
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }
}
