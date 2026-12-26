package com.nebula.scribe.memory;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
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
import com.nebula.scribe.util.JsonLists;
import com.nebula.scribe.vo.MemoryRecallHitVO;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 基于 MySQL 实体与关键词加权的默认记忆召回实现（L3 V1）
 * 1. 零向量库与 Embedding 依赖，直接扫描单章记忆卡、伏笔、实体状态、设定详情与章节片段进行加权打分
 * 2. 后续升级 {@code nebula-sdk-ai-rag} 向量检索时，仅需注册自定义 {@link ScribeMemoryRetriever} Bean 即可替换
 *
 * @date: 2026-12-26 18:08:00
 * @author xiangqian
 */
@RequiredArgsConstructor
public class KeywordScribeMemoryRetriever implements ScribeMemoryRetriever {

    /**
     * 片段最大展示字符数
     */
    private static final int MAX_SNIPPET_LEN = 220;

    /**
     * 设定条目数据访问接口
     */
    private final ScribeLoreEntryMapper loreMapper;

    /**
     * 单章记忆卡数据访问接口
     */
    private final ScribeChapterMemoryMapper chapterMemoryMapper;

    /**
     * 伏笔账本数据访问接口
     */
    private final ScribeForeshadowingMapper foreshadowingMapper;

    /**
     * 实体状态数据访问接口
     */
    private final ScribeEntityStateMapper entityStateMapper;

    /**
     * 章节正文数据访问接口
     */
    private final ScribeChapterMapper chapterMapper;

    /**
     * 返回检索引擎标识
     *
     * @return {@code keyword}
     */
    @Override
    public String retrieverType() {
        return "keyword";
    }

    /**
     * 按焦点设定条目与查询词在作品全部记忆层及历史章节中加权召回 Top-K 片段
     *
     * @param workId       作品ID
     * @param query        检索关键词或场景描述
     * @param focusLoreIds 焦点设定条目ID列表
     * @param limit        最多返回条数
     * @return 按相关度降序排列的召回结果
     */
    @Override
    public List<MemoryRecallHitVO> recall(Long workId, String query, List<Long> focusLoreIds, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 30));
        Set<Long> focusSet = new HashSet<>(JsonLists.cleanLongs(focusLoreIds));

        List<ScribeLoreEntry> loreEntries = loreMapper.selectList(
                new LambdaQueryWrapper<ScribeLoreEntry>().eq(ScribeLoreEntry::getWorkId, workId));
        Map<Long, ScribeLoreEntry> loreById = new HashMap<>(loreEntries.size());
        for (ScribeLoreEntry entry : loreEntries) {
            loreById.put(entry.getId(), entry);
        }

        // 从查询串与焦点设定名构建检索词集合（自动识别查询中提及的已有设定名/别名）
        Set<String> terms = extractTerms(query, loreEntries, focusSet);
        if (terms.isEmpty() && focusSet.isEmpty()) {
            return List.of();
        }

        List<MemoryRecallHitVO> candidates = new ArrayList<>();

        // 1. 检索单章记忆卡
        List<ScribeChapterMemory> chMemories = chapterMemoryMapper.selectList(
                new LambdaQueryWrapper<ScribeChapterMemory>().eq(ScribeChapterMemory::getWorkId, workId));
        List<ScribeChapter> chapters = chapterMapper.selectList(
                new LambdaQueryWrapper<ScribeChapter>()
                        .eq(ScribeChapter::getWorkId, workId)
                        .orderByAsc(ScribeChapter::getSortOrder));
        Map<Long, ScribeChapter> chapterById = new HashMap<>(chapters.size());
        for (ScribeChapter ch : chapters) {
            chapterById.put(ch.getId(), ch);
        }

        for (ScribeChapterMemory mem : chMemories) {
            ScribeChapter ch = chapterById.get(mem.getChapterId());
            String title = ch != null ? ch.getTitle() : ("章节 #" + mem.getChapterId());
            String combined = safe(title) + " " + safe(mem.getSummary()) + " "
                    + String.join(" ", JsonLists.read(mem.getKeyEvents())) + " " + safe(mem.getEndingHook());
            List<Long> featured = JsonLists.readLongs(mem.getFeaturedLoreIds());
            ScoreResult scored = score(combined, terms, featured, focusSet, 1.3);
            if (scored.score > 0) {
                candidates.add(buildHit("chapter_memory", String.valueOf(mem.getChapterId()),
                        "单章记忆 · " + title, truncate(mem.getSummary()), scored));
            }
        }

        // 2. 检索伏笔账本
        List<ScribeForeshadowing> shadows = foreshadowingMapper.selectList(
                new LambdaQueryWrapper<ScribeForeshadowing>().eq(ScribeForeshadowing::getWorkId, workId));
        for (ScribeForeshadowing fs : shadows) {
            String combined = safe(fs.getTitle()) + " " + safe(fs.getDetail()) + " " + safe(fs.getPayoffHint());
            List<Long> related = JsonLists.readLongs(fs.getRelatedLoreIds());
            double boost = "open".equals(fs.getStatus()) ? 1.5 : 1.0;
            ScoreResult scored = score(combined, terms, related, focusSet, boost);
            if (scored.score > 0) {
                candidates.add(buildHit("foreshadowing", String.valueOf(fs.getId()),
                        "伏笔 · " + fs.getTitle(), truncate(fs.getDetail()), scored));
            }
        }

        // 3. 检索实体状态快照
        List<ScribeEntityState> states = entityStateMapper.selectList(
                new LambdaQueryWrapper<ScribeEntityState>().eq(ScribeEntityState::getWorkId, workId));
        for (ScribeEntityState st : states) {
            ScribeLoreEntry lore = loreById.get(st.getLoreEntryId());
            String name = lore != null ? lore.getName() : ("设定 #" + st.getLoreEntryId());
            String combined = name + " " + safe(st.getCurrentLocation()) + " " + safe(st.getStatusSummary())
                    + " " + String.join(" ", JsonLists.read(st.getPossessions()))
                    + " " + safe(st.getActiveGoals()) + " " + safe(st.getSecretKnowledge());
            ScoreResult scored = score(combined, terms, List.of(st.getLoreEntryId()), focusSet, 1.4);
            if (scored.score > 0) {
                candidates.add(buildHit("entity_state", String.valueOf(st.getLoreEntryId()),
                        "状态快照 · " + name, truncate(st.getStatusSummary()), scored));
            }
        }

        // 4. 检索设定详情
        for (ScribeLoreEntry lore : loreEntries) {
            String combined = safe(lore.getName()) + " " + String.join(" ", JsonLists.read(lore.getAliases()))
                    + " " + safe(lore.getSummary()) + " " + safe(lore.getDetail());
            ScoreResult scored = score(combined, terms, List.of(lore.getId()), focusSet, 1.1);
            if (scored.score > 0) {
                String snippetSource = StringUtils.hasText(lore.getSummary()) ? lore.getSummary() : lore.getDetail();
                candidates.add(buildHit("lore", String.valueOf(lore.getId()),
                        "设定 · " + lore.getName(), truncate(snippetSource), scored));
            }
        }

        // 5. 检索章节正文局部片段（捞出记忆卡未覆盖的细节原句）
        for (ScribeChapter ch : chapters) {
            if (!StringUtils.hasText(ch.getContent())) {
                continue;
            }
            ScoreResult scored = score(ch.getContent(), terms, List.of(), Set.of(), 0.9);
            if (scored.score > 0) {
                String excerpt = extractExcerpt(ch.getContent(), scored.matched);
                candidates.add(buildHit("chapter_excerpt", String.valueOf(ch.getId()),
                        "原文细节 · " + ch.getTitle(), excerpt, scored));
            }
        }

        return candidates.stream()
                .sorted(Comparator.comparingDouble(MemoryRecallHitVO::getScore).reversed())
                .limit(safeLimit)
                .toList();
    }

    /**
     * 提取查询关键词并融合焦点设定名称与别名
     *
     * @param query       原始查询串
     * @param loreEntries 作品全部设定
     * @param focusSet    焦点设定ID集合
     * @return 去重后的检索词集合
     */
    private Set<String> extractTerms(String query, List<ScribeLoreEntry> loreEntries, Set<Long> focusSet) {
        Set<String> terms = new LinkedHashSet<>();
        if (StringUtils.hasText(query)) {
            String normalized = query.trim();
            String[] parts = normalized.split("[\\s,，。！？、；：;:()（）【】\\[\\]\"'“”‘’]+");
            for (String p : parts) {
                if (p.length() >= 2) {
                    terms.add(p);
                }
            }
            // 若查询整句本身含既有设定名或别名，将其精准拆为实体词并补入焦点集合
            for (ScribeLoreEntry lore : loreEntries) {
                if (StringUtils.hasText(lore.getName()) && normalized.contains(lore.getName())) {
                    terms.add(lore.getName());
                    focusSet.add(lore.getId());
                }
                for (String alias : JsonLists.read(lore.getAliases())) {
                    if (alias.length() >= 2 && normalized.contains(alias)) {
                        terms.add(alias);
                        focusSet.add(lore.getId());
                    }
                }
            }
        }
        for (ScribeLoreEntry lore : loreEntries) {
            if (focusSet.contains(lore.getId()) && StringUtils.hasText(lore.getName())) {
                terms.add(lore.getName());
            }
        }
        return terms;
    }

    /**
     * 计算单条候选记录的加权命中分数
     *
     * @param text          候选文本
     * @param terms         检索词集合
     * @param linkedLoreIds 候选关联设定ID列表
     * @param focusSet      焦点设定ID集合
     * @param layerBoost    来源层权重系数
     * @return 得分及命中词详情
     */
    private ScoreResult score(String text,
                              Set<String> terms,
                              List<Long> linkedLoreIds,
                              Set<Long> focusSet,
                              double layerBoost) {
        String lower = safe(text).toLowerCase(Locale.ROOT);
        double points = 0.0;
        List<String> matched = new ArrayList<>();

        for (String term : terms) {
            if (lower.contains(term.toLowerCase(Locale.ROOT))) {
                points += Math.min(3.0, 1.0 + term.length() * 0.2);
                matched.add(term);
            }
        }
        for (Long id : linkedLoreIds) {
            if (focusSet.contains(id)) {
                points += 2.5;
            }
        }
        double finalScore = Math.round(points * layerBoost * 100.0) / 100.0;
        return new ScoreResult(finalScore, matched);
    }

    /**
     * 围绕首个命中词截取原文上下文片段
     *
     * @param content 完整章节正文
     * @param matched 命中词列表
     * @return 截取后的可读片段
     */
    private String extractExcerpt(String content, List<String> matched) {
        int idx = 0;
        if (!matched.isEmpty()) {
            int found = content.toLowerCase(Locale.ROOT).indexOf(matched.getFirst().toLowerCase(Locale.ROOT));
            if (found >= 0) {
                idx = Math.max(0, found - 45);
            }
        }
        int end = Math.min(content.length(), idx + MAX_SNIPPET_LEN);
        String slice = content.substring(idx, end).replaceAll("\\s+", " ").trim();
        return (idx > 0 ? "…" : "") + slice + (end < content.length() ? "…" : "");
    }

    /**
     * 构造统一命中视图对象
     *
     * @param sourceType 来源类型
     * @param sourceId   来源主键
     * @param title      标题
     * @param snippet    摘要片段
     * @param scored     打分结果
     * @return 命中视图
     */
    private MemoryRecallHitVO buildHit(String sourceType,
                                       String sourceId,
                                       String title,
                                       String snippet,
                                       ScoreResult scored) {
        MemoryRecallHitVO vo = new MemoryRecallHitVO();
        vo.setSourceType(sourceType);
        vo.setSourceId(sourceId);
        vo.setTitle(title);
        vo.setSnippet(snippet);
        vo.setScore(scored.score);
        vo.setMatchedTerms(scored.matched);
        return vo;
    }

    /**
     * 截断超长文本
     *
     * @param text 原文
     * @return 截断后的文本
     */
    private static String truncate(String text) {
        String clean = safe(text).replaceAll("\\s+", " ").trim();
        if (clean.length() <= MAX_SNIPPET_LEN) {
            return clean;
        }
        return clean.substring(0, MAX_SNIPPET_LEN) + "…";
    }

    /**
     * 空安全字符串转换
     *
     * @param value 原字符串
     * @return 非空字符串
     */
    private static String safe(String value) {
        return value == null ? "" : value;
    }

    /**
     * 内部打分结果记录
     *
     * @param score   加权总分
     * @param matched 命中的检索词列表
     * @date: 2026-12-26 18:08:00
     * @author xiangqian
     */
    private record ScoreResult(
            /**
             * 加权总分
             */
            double score,
            /**
             * 命中的关键词列表
             */
            List<String> matched
    ) {
    }
}
