package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.ChapterMemorySaveRequest;
import com.nebula.scribe.dto.EntityStateSaveRequest;
import com.nebula.scribe.dto.ForeshadowingSaveRequest;
import com.nebula.scribe.dto.WritingStyleSaveRequest;
import com.nebula.scribe.entity.ScribeChapter;
import com.nebula.scribe.entity.ScribeChapterMemory;
import com.nebula.scribe.entity.ScribeEntityState;
import com.nebula.scribe.entity.ScribeForeshadowing;
import com.nebula.scribe.entity.ScribeLoreEntry;
import com.nebula.scribe.entity.ScribeWork;
import com.nebula.scribe.entity.ScribeWritingStyle;
import com.nebula.scribe.enums.ForeshadowingPriority;
import com.nebula.scribe.enums.ForeshadowingStatus;
import com.nebula.scribe.enums.WorkType;
import com.nebula.scribe.mapper.ScribeChapterMapper;
import com.nebula.scribe.mapper.ScribeChapterMemoryMapper;
import com.nebula.scribe.mapper.ScribeEntityStateMapper;
import com.nebula.scribe.mapper.ScribeForeshadowingMapper;
import com.nebula.scribe.mapper.ScribeLoreEntryMapper;
import com.nebula.scribe.mapper.ScribeWritingStyleMapper;
import com.nebula.scribe.memory.ScribeMemoryRetriever;
import com.nebula.scribe.memory.ScribeMemoryVectorIndexer;
import com.nebula.scribe.service.ScribeLoreService;
import com.nebula.scribe.service.ScribeMemoryService;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.util.JsonLists;
import com.nebula.scribe.vo.ChapterMemoryVO;
import com.nebula.scribe.vo.EntityStateVO;
import com.nebula.scribe.vo.ForeshadowingVO;
import com.nebula.scribe.vo.LoreEntryVO;
import com.nebula.scribe.vo.MemoryRecallHitVO;
import com.nebula.scribe.vo.WritingContextPackVO;
import com.nebula.scribe.vo.WritingStyleVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 长篇小说 4 层记忆业务服务实现
 * 1. 管理 L0 文风硬规则、L1 单章记忆卡、L2 伏笔账本与实体最新状态快照，全部经 {@link ScribeWorkGuard} 校验归属
 * 2. 通过可插拔 {@link ScribeMemoryRetriever} 组装 L0+L1+L2+L3 写作上下文包，并输出可直接注入大模型的结构化提示块
 *
 * @date: 2026-12-26 18:12:00
 * @author xiangqian
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScribeMemoryServiceImpl implements ScribeMemoryService {

    /**
     * 写作上下文 L1 最多携带的近期单章记忆卡数量
     */
    private static final int MAX_RECENT_CHAPTER_MEMORIES = 12;

    /**
     * 上一章末尾衔接原文最大截取字数
     */
    private static final int PREVIOUS_TAIL_CHARS = 700;

    /**
     * 默认 L3 召回条数
     */
    private static final int DEFAULT_RECALL_HITS = 6;

    /**
     * 文风规则数据访问接口
     */
    private final ScribeWritingStyleMapper styleMapper;

    /**
     * 单章记忆卡数据访问接口
     */
    private final ScribeChapterMemoryMapper chapterMemoryMapper;

    /**
     * 伏笔账本数据访问接口
     */
    private final ScribeForeshadowingMapper foreshadowingMapper;

    /**
     * 实体状态快照数据访问接口
     */
    private final ScribeEntityStateMapper entityStateMapper;

    /**
     * 章节数据访问接口
     */
    private final ScribeChapterMapper chapterMapper;

    /**
     * 设定条目数据访问接口
     */
    private final ScribeLoreEntryMapper loreMapper;

    /**
     * 设定库业务服务（用于加载已固定设定详情）
     */
    private final ScribeLoreService loreService;

    /**
     * 可插拔 L3 记忆检索引擎（默认关键词实现，后续可无缝切向量 RAG）
     */
    private final ScribeMemoryRetriever memoryRetriever;

    /**
     * 可选向量索引同步器（接入 nebula-sdk-ai-rag 时自动注入；单测不注入时静默跳过）
     */
    @Autowired(required = false)
    private ScribeMemoryVectorIndexer vectorIndexer;

    /**
     * 作品归属守卫
     */
    private final ScribeWorkGuard workGuard;

    /**
     * 获取作品 L0 文风与硬规则记忆
     *
     * @param workId 作品ID
     * @return 文风规则视图
     */
    @Override
    public WritingStyleVO getWritingStyle(Long workId) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        ScribeWritingStyle entity = styleMapper.selectOne(
                new LambdaQueryWrapper<ScribeWritingStyle>().eq(ScribeWritingStyle::getWorkId, work.getId()));
        if (entity == null) {
            WritingStyleVO empty = new WritingStyleVO();
            empty.setWorkId(work.getId());
            empty.setTabooRules(List.of());
            return empty;
        }
        return toStyleVO(entity);
    }

    /**
     * 保存作品 L0 文风与硬规则记忆（存在则更新，不存在则创建）
     *
     * @param workId 作品ID
     * @param req    保存请求体
     * @return 保存后的文风规则视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public WritingStyleVO saveWritingStyle(Long workId, WritingStyleSaveRequest req) {
        if (req == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请求参数不能为空");
        }
        ScribeWork work = workGuard.requireOwnedWork(workId);
        ScribeWritingStyle existing = styleMapper.selectOne(
                new LambdaQueryWrapper<ScribeWritingStyle>().eq(ScribeWritingStyle::getWorkId, work.getId()));

        String tabooJson = JsonLists.write(req.getTabooRules());
        if (existing == null) {
            ScribeWritingStyle created = new ScribeWritingStyle();
            created.setWorkId(work.getId());
            created.setPov(trimToNull(req.getPov()));
            created.setTenseAndTone(trimToNull(req.getTenseAndTone()));
            created.setPacingRule(trimToNull(req.getPacingRule()));
            created.setTabooRules(tabooJson);
            created.setPromptRules(trimToNull(req.getPromptRules()));
            styleMapper.insert(created);
            log.info("作品 L0 文风规则记忆已创建, workId={}", work.getId());
            return toStyleVO(created);
        }

        styleMapper.update(new ScribeWritingStyle(), new LambdaUpdateWrapper<ScribeWritingStyle>()
                .eq(ScribeWritingStyle::getId, existing.getId())
                .set(ScribeWritingStyle::getPov, trimToNull(req.getPov()))
                .set(ScribeWritingStyle::getTenseAndTone, trimToNull(req.getTenseAndTone()))
                .set(ScribeWritingStyle::getPacingRule, trimToNull(req.getPacingRule()))
                .set(ScribeWritingStyle::getTabooRules, tabooJson)
                .set(ScribeWritingStyle::getPromptRules, trimToNull(req.getPromptRules())));
        log.info("作品 L0 文风规则记忆已更新, workId={}", work.getId());
        ScribeWritingStyle refreshed = styleMapper.selectById(existing.getId());
        return toStyleVO(refreshed != null ? refreshed : existing);
    }

    /**
     * 查询作品全部 L1 单章记忆卡（按章节目录顺序排列）
     *
     * @param workId 作品ID
     * @return 单章记忆卡列表
     */
    @Override
    public List<ChapterMemoryVO> listChapterMemories(Long workId) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        List<ScribeChapterMemory> memories = chapterMemoryMapper.selectList(
                new LambdaQueryWrapper<ScribeChapterMemory>().eq(ScribeChapterMemory::getWorkId, work.getId()));
        if (memories.isEmpty()) {
            return List.of();
        }
        List<ScribeChapter> chapters = chapterMapper.selectList(
                new LambdaQueryWrapper<ScribeChapter>()
                        .eq(ScribeChapter::getWorkId, work.getId())
                        .orderByAsc(ScribeChapter::getSortOrder)
                        .orderByAsc(ScribeChapter::getId));
        Map<Long, ScribeChapter> chapterById = new HashMap<>(chapters.size());
        Map<Long, Integer> orderIndex = new HashMap<>(chapters.size());
        for (int i = 0; i < chapters.size(); i++) {
            ScribeChapter ch = chapters.get(i);
            chapterById.put(ch.getId(), ch);
            orderIndex.put(ch.getId(), i);
        }

        return memories.stream()
                .sorted(Comparator.comparingInt(m -> orderIndex.getOrDefault(m.getChapterId(), Integer.MAX_VALUE)))
                .map(m -> toChapterMemoryVO(m, chapterById.get(m.getChapterId())))
                .toList();
    }

    /**
     * 保存指定章节的 L1 单章记忆卡
     *
     * @param workId    作品ID
     * @param chapterId 章节ID
     * @param req       保存请求体
     * @return 保存后的单章记忆卡视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChapterMemoryVO saveChapterMemory(Long workId, Long chapterId, ChapterMemorySaveRequest req) {
        if (req == null || !StringUtils.hasText(req.getSummary())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "章节摘要不能为空");
        }
        ScribeWork work = workGuard.requireOwnedWork(workId);
        ScribeChapter chapter = requireOwnedChapter(work.getId(), chapterId);
        List<Long> loreIds = JsonLists.cleanLongs(req.getFeaturedLoreIds());
        ensureLoresOwned(work.getId(), loreIds);

        Long revision = req.getSourceRevision() != null ? req.getSourceRevision() : chapter.getRevision();
        ScribeChapterMemory existing = chapterMemoryMapper.selectOne(
                new LambdaQueryWrapper<ScribeChapterMemory>()
                        .eq(ScribeChapterMemory::getWorkId, work.getId())
                        .eq(ScribeChapterMemory::getChapterId, chapter.getId()));

        if (existing == null) {
            ScribeChapterMemory created = new ScribeChapterMemory();
            created.setWorkId(work.getId());
            created.setChapterId(chapter.getId());
            created.setSummary(req.getSummary().trim());
            created.setKeyEvents(JsonLists.write(req.getKeyEvents()));
            created.setFeaturedLoreIds(JsonLists.writeLongs(loreIds));
            created.setEndingHook(trimToNull(req.getEndingHook()));
            created.setSourceRevision(revision);
            chapterMemoryMapper.insert(created);
            if (vectorIndexer != null) {
                vectorIndexer.indexChapterMemory(created, chapter.getTitle());
            }
            log.info("单章 L1 记忆卡已创建, workId={}, chapterId={}, revision={}", work.getId(), chapter.getId(), revision);
            return toChapterMemoryVO(created, chapter);
        }

        chapterMemoryMapper.update(new ScribeChapterMemory(), new LambdaUpdateWrapper<ScribeChapterMemory>()
                .eq(ScribeChapterMemory::getId, existing.getId())
                .set(ScribeChapterMemory::getSummary, req.getSummary().trim())
                .set(ScribeChapterMemory::getKeyEvents, JsonLists.write(req.getKeyEvents()))
                .set(ScribeChapterMemory::getFeaturedLoreIds, JsonLists.writeLongs(loreIds))
                .set(ScribeChapterMemory::getEndingHook, trimToNull(req.getEndingHook()))
                .set(ScribeChapterMemory::getSourceRevision, revision));
        log.info("单章 L1 记忆卡已更新, workId={}, chapterId={}, revision={}", work.getId(), chapter.getId(), revision);
        ScribeChapterMemory refreshed = chapterMemoryMapper.selectById(existing.getId());
        ScribeChapterMemory target = refreshed != null ? refreshed : existing;
        if (vectorIndexer != null) {
            vectorIndexer.indexChapterMemory(target, chapter.getTitle());
        }
        return toChapterMemoryVO(target, chapter);
    }

    /**
     * 查询作品 L2 伏笔账本
     *
     * @param workId 作品ID
     * @param status 可选状态过滤
     * @return 排序后的伏笔列表
     */
    @Override
    public List<ForeshadowingVO> listForeshadowings(Long workId, String status) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        if (StringUtils.hasText(status) && !ForeshadowingStatus.isValid(status.trim())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "伏笔状态取值不合法");
        }
        List<ScribeForeshadowing> list = foreshadowingMapper.selectList(
                new LambdaQueryWrapper<ScribeForeshadowing>()
                        .eq(ScribeForeshadowing::getWorkId, work.getId())
                        .eq(StringUtils.hasText(status), ScribeForeshadowing::getStatus,
                                status != null ? status.trim() : null)
                        .orderByDesc(ScribeForeshadowing::getUpdateTime)
                        .orderByDesc(ScribeForeshadowing::getId));
        return list.stream()
                .sorted(Comparator
                        .comparingInt((ScribeForeshadowing f) -> ForeshadowingStatus.OPEN.getCode().equals(f.getStatus()) ? 0 : 1)
                        .thenComparingInt(f -> ForeshadowingPriority.weightOf(f.getPriority())))
                .map(this::toForeshadowingVO)
                .toList();
    }

    /**
     * 新建 L2 伏笔记录
     *
     * @param workId 作品ID
     * @param req    保存请求体
     * @return 新建后的伏笔视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ForeshadowingVO createForeshadowing(Long workId, ForeshadowingSaveRequest req) {
        validateForeshadowingRequest(req);
        ScribeWork work = workGuard.requireOwnedWork(workId);
        if (req.getPlantedChapterId() != null) {
            requireOwnedChapter(work.getId(), req.getPlantedChapterId());
        }
        if (req.getPayoffChapterId() != null) {
            requireOwnedChapter(work.getId(), req.getPayoffChapterId());
        }
        List<Long> relatedLoreIds = JsonLists.cleanLongs(req.getRelatedLoreIds());
        ensureLoresOwned(work.getId(), relatedLoreIds);

        ScribeForeshadowing entity = new ScribeForeshadowing();
        entity.setWorkId(work.getId());
        entity.setTitle(req.getTitle().trim());
        entity.setDetail(req.getDetail().trim());
        entity.setStatus(StringUtils.hasText(req.getStatus()) ? req.getStatus().trim() : ForeshadowingStatus.OPEN.getCode());
        entity.setPriority(StringUtils.hasText(req.getPriority()) ? req.getPriority().trim() : ForeshadowingPriority.MEDIUM.getCode());
        entity.setPlantedChapterId(req.getPlantedChapterId());
        entity.setPayoffChapterId(req.getPayoffChapterId());
        entity.setPayoffHint(trimToNull(req.getPayoffHint()));
        entity.setRelatedLoreIds(JsonLists.writeLongs(relatedLoreIds));
        foreshadowingMapper.insert(entity);
        if (vectorIndexer != null) {
            vectorIndexer.indexForeshadowing(entity);
        }

        log.info("L2 伏笔已登记, foreshadowingId={}, workId={}, status={}, priority={}",
                entity.getId(), work.getId(), entity.getStatus(), entity.getPriority());
        return toForeshadowingVO(entity);
    }

    /**
     * 更新 L2 伏笔记录
     *
     * @param workId 作品ID
     * @param id     伏笔ID
     * @param req    保存请求体
     * @return 更新后的伏笔视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ForeshadowingVO updateForeshadowing(Long workId, Long id, ForeshadowingSaveRequest req) {
        validateForeshadowingRequest(req);
        ScribeWork work = workGuard.requireOwnedWork(workId);
        ScribeForeshadowing current = requireOwnedForeshadowing(work.getId(), id);

        if (req.getPlantedChapterId() != null) {
            requireOwnedChapter(work.getId(), req.getPlantedChapterId());
        }
        if (req.getPayoffChapterId() != null) {
            requireOwnedChapter(work.getId(), req.getPayoffChapterId());
        }
        List<Long> relatedLoreIds = JsonLists.cleanLongs(req.getRelatedLoreIds());
        ensureLoresOwned(work.getId(), relatedLoreIds);

        String status = StringUtils.hasText(req.getStatus()) ? req.getStatus().trim() : current.getStatus();
        String priority = StringUtils.hasText(req.getPriority()) ? req.getPriority().trim() : current.getPriority();

        foreshadowingMapper.update(new ScribeForeshadowing(), new LambdaUpdateWrapper<ScribeForeshadowing>()
                .eq(ScribeForeshadowing::getId, current.getId())
                .eq(ScribeForeshadowing::getWorkId, work.getId())
                .set(ScribeForeshadowing::getTitle, req.getTitle().trim())
                .set(ScribeForeshadowing::getDetail, req.getDetail().trim())
                .set(ScribeForeshadowing::getStatus, status)
                .set(ScribeForeshadowing::getPriority, priority)
                .set(ScribeForeshadowing::getPlantedChapterId, req.getPlantedChapterId())
                .set(ScribeForeshadowing::getPayoffChapterId, req.getPayoffChapterId())
                .set(ScribeForeshadowing::getPayoffHint, trimToNull(req.getPayoffHint()))
                .set(ScribeForeshadowing::getRelatedLoreIds, JsonLists.writeLongs(relatedLoreIds)));
        log.info("L2 伏笔已更新, foreshadowingId={}, workId={}, status={}", current.getId(), work.getId(), status);
        ScribeForeshadowing refreshed = foreshadowingMapper.selectById(current.getId());
        ScribeForeshadowing target = refreshed != null ? refreshed : current;
        if (vectorIndexer != null) {
            vectorIndexer.indexForeshadowing(target);
        }
        return toForeshadowingVO(target);
    }

    /**
     * 逻辑删除 L2 伏笔记录
     *
     * @param workId 作品ID
     * @param id     伏笔ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteForeshadowing(Long workId, Long id) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        ScribeForeshadowing current = requireOwnedForeshadowing(work.getId(), id);
        ScribeForeshadowing patch = new ScribeForeshadowing();
        patch.setId(current.getId());
        patch.setDeleteTime(LocalDateTime.now());
        foreshadowingMapper.updateById(patch);
        foreshadowingMapper.deleteById(current.getId());
        if (vectorIndexer != null) {
            vectorIndexer.deleteForeshadowing(work.getId(), current.getId());
        }
        log.info("L2 伏笔已删除, foreshadowingId={}, workId={}", current.getId(), work.getId());
    }

    /**
     * 查询作品下全部 L2 角色与实体最新状态快照
     *
     * @param workId 作品ID
     * @return 实体状态列表
     */
    @Override
    public List<EntityStateVO> listEntityStates(Long workId) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        List<ScribeEntityState> states = entityStateMapper.selectList(
                new LambdaQueryWrapper<ScribeEntityState>()
                        .eq(ScribeEntityState::getWorkId, work.getId())
                        .orderByDesc(ScribeEntityState::getUpdateTime)
                        .orderByAsc(ScribeEntityState::getId));
        if (states.isEmpty()) {
            return List.of();
        }
        List<Long> loreIds = states.stream().map(ScribeEntityState::getLoreEntryId).distinct().toList();
        List<ScribeLoreEntry> lores = loreMapper.selectList(
                new LambdaQueryWrapper<ScribeLoreEntry>()
                        .eq(ScribeLoreEntry::getWorkId, work.getId())
                        .in(ScribeLoreEntry::getId, loreIds));
        Map<Long, ScribeLoreEntry> loreById = new HashMap<>(lores.size());
        for (ScribeLoreEntry lore : lores) {
            loreById.put(lore.getId(), lore);
        }
        return states.stream()
                .map(st -> toEntityStateVO(st, loreById.get(st.getLoreEntryId())))
                .toList();
    }

    /**
     * 保存指定设定条目的 L2 最新状态快照
     *
     * @param workId      作品ID
     * @param loreEntryId 设定条目ID
     * @param req         状态保存请求体
     * @return 保存后的状态快照视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public EntityStateVO saveEntityState(Long workId, Long loreEntryId, EntityStateSaveRequest req) {
        if (req == null || !StringUtils.hasText(req.getStatusSummary())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "当前状态描述不能为空");
        }
        ScribeWork work = workGuard.requireOwnedWork(workId);
        ScribeLoreEntry lore = requireOwnedLore(work.getId(), loreEntryId);
        if (req.getAsOfChapterId() != null) {
            requireOwnedChapter(work.getId(), req.getAsOfChapterId());
        }

        String possessionsJson = JsonLists.write(req.getPossessions());
        ScribeEntityState existing = entityStateMapper.selectOne(
                new LambdaQueryWrapper<ScribeEntityState>()
                        .eq(ScribeEntityState::getWorkId, work.getId())
                        .eq(ScribeEntityState::getLoreEntryId, lore.getId()));

        if (existing == null) {
            ScribeEntityState created = new ScribeEntityState();
            created.setWorkId(work.getId());
            created.setLoreEntryId(lore.getId());
            created.setAsOfChapterId(req.getAsOfChapterId());
            created.setCurrentLocation(trimToNull(req.getCurrentLocation()));
            created.setStatusSummary(req.getStatusSummary().trim());
            created.setPossessions(possessionsJson);
            created.setActiveGoals(trimToNull(req.getActiveGoals()));
            created.setSecretKnowledge(trimToNull(req.getSecretKnowledge()));
            entityStateMapper.insert(created);
            if (vectorIndexer != null) {
                vectorIndexer.indexEntityState(created, lore.getName());
            }
            log.info("L2 实体状态快照已创建, workId={}, loreEntryId={}", work.getId(), lore.getId());
            return toEntityStateVO(created, lore);
        }

        entityStateMapper.update(new ScribeEntityState(), new LambdaUpdateWrapper<ScribeEntityState>()
                .eq(ScribeEntityState::getId, existing.getId())
                .set(ScribeEntityState::getAsOfChapterId, req.getAsOfChapterId())
                .set(ScribeEntityState::getCurrentLocation, trimToNull(req.getCurrentLocation()))
                .set(ScribeEntityState::getStatusSummary, req.getStatusSummary().trim())
                .set(ScribeEntityState::getPossessions, possessionsJson)
                .set(ScribeEntityState::getActiveGoals, trimToNull(req.getActiveGoals()))
                .set(ScribeEntityState::getSecretKnowledge, trimToNull(req.getSecretKnowledge())));
        log.info("L2 实体状态快照已更新, workId={}, loreEntryId={}", work.getId(), lore.getId());
        ScribeEntityState refreshed = entityStateMapper.selectById(existing.getId());
        ScribeEntityState target = refreshed != null ? refreshed : existing;
        if (vectorIndexer != null) {
            vectorIndexer.indexEntityState(target, lore.getName());
        }
        return toEntityStateVO(target, lore);
    }

    /**
     * 逻辑删除指定设定条目的状态快照
     *
     * @param workId      作品ID
     * @param loreEntryId 设定条目ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteEntityState(Long workId, Long loreEntryId) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        ScribeEntityState existing = entityStateMapper.selectOne(
                new LambdaQueryWrapper<ScribeEntityState>()
                        .eq(ScribeEntityState::getWorkId, work.getId())
                        .eq(ScribeEntityState::getLoreEntryId, loreEntryId));
        if (existing == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "实体状态快照不存在");
        }
        ScribeEntityState patch = new ScribeEntityState();
        patch.setId(existing.getId());
        patch.setDeleteTime(LocalDateTime.now());
        entityStateMapper.updateById(patch);
        entityStateMapper.deleteById(existing.getId());
        if (vectorIndexer != null) {
            vectorIndexer.deleteEntityState(work.getId(), loreEntryId);
        }
        log.info("L2 实体状态快照已删除, workId={}, loreEntryId={}", work.getId(), loreEntryId);
    }

    /**
     * 通过可插拔 L3 召回器检索作品历史记忆与细节
     *
     * @param workId       作品ID
     * @param query        检索关键词或场景提示
     * @param focusLoreIds 焦点设定ID列表
     * @param limit        最多返回条数
     * @return 命中列表
     */
    @Override
    public List<MemoryRecallHitVO> searchMemory(Long workId, String query, List<Long> focusLoreIds, int limit) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        return memoryRetriever.recall(work.getId(), query, focusLoreIds, limit);
    }

    /**
     * 装配 L0 + L1 + L2 + L3 完整写作上下文包，并渲染可直接注入大模型的 Markdown 提示块
     *
     * @param workId        作品ID
     * @param chapterId     可选当前聚焦章节ID
     * @param sceneHint     可选本场/本章剧情提示词
     * @param focusLoreIds  可选出场角色/道具设定ID列表
     * @param maxRecallHits 可选 L3 最多召回条数
     * @return 完整写作上下文包
     */
    @Override
    public WritingContextPackVO assembleWritingContext(Long workId,
                                                       Long chapterId,
                                                       String sceneHint,
                                                       List<Long> focusLoreIds,
                                                       Integer maxRecallHits) {
        return assembleWritingContext(workId, chapterId, sceneHint, focusLoreIds, maxRecallHits, null);
    }

    /**
     * 按可选 Token 预算优先级装配 L0 + L1 + L2 + L3 写作上下文包
     */
    @Override
    public WritingContextPackVO assembleWritingContext(Long workId,
                                                       Long chapterId,
                                                       String sceneHint,
                                                       List<Long> focusLoreIds,
                                                       Integer maxRecallHits,
                                                       Integer tokenBudget) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        int recallLimit = maxRecallHits != null ? Math.max(1, Math.min(maxRecallHits, 20)) : DEFAULT_RECALL_HITS;
        Integer safeBudget = (tokenBudget != null && tokenBudget > 0) ? Math.max(400, tokenBudget) : null;

        // L0：文风规则 + 已固定核心设定
        WritingStyleVO l0Style = getWritingStyle(work.getId());
        List<LoreEntryVO> l0Pinned = loreService.list(work.getId(), null).stream()
                .filter(item -> Boolean.TRUE.equals(item.getPinned()))
                .map(item -> loreService.detail(work.getId(), item.getId()))
                .toList();

        // L1：按章节序定位当前章前序单章记忆卡 + 上一章末尾原文衔接片段
        List<ScribeChapter> orderedChapters = chapterMapper.selectList(
                new LambdaQueryWrapper<ScribeChapter>()
                        .eq(ScribeChapter::getWorkId, work.getId())
                        .orderByAsc(ScribeChapter::getSortOrder)
                        .orderByAsc(ScribeChapter::getId));
        List<ChapterMemoryVO> allMemories = listChapterMemories(work.getId());

        String currentChapterTitle = null;
        String previousTail = null;
        List<ChapterMemoryVO> recentMemories = allMemories;
        if (!orderedChapters.isEmpty()) {
            int targetIdx = orderedChapters.size() - 1;
            if (chapterId != null) {
                for (int i = 0; i < orderedChapters.size(); i++) {
                    if (Objects.equals(orderedChapters.get(i).getId(), chapterId)) {
                        targetIdx = i;
                        currentChapterTitle = orderedChapters.get(i).getTitle();
                        break;
                    }
                }
                int prevIdx = targetIdx - 1;
                if (prevIdx >= 0) {
                    previousTail = extractTail(orderedChapters.get(prevIdx).getContent());
                }
                // 仅保留当前章及之前的记忆卡，防止剧透未来章节
                Map<Long, Integer> idxMap = new HashMap<>(orderedChapters.size());
                for (int i = 0; i < orderedChapters.size(); i++) {
                    idxMap.put(orderedChapters.get(i).getId(), i);
                }
                final int cutOff = targetIdx;
                recentMemories = allMemories.stream()
                        .filter(m -> idxMap.getOrDefault(m.getChapterId(), Integer.MAX_VALUE) <= cutOff)
                        .toList();
            } else {
                previousTail = extractTail(orderedChapters.get(targetIdx).getContent());
            }
        }
        if (recentMemories.size() > MAX_RECENT_CHAPTER_MEMORIES) {
            recentMemories = new ArrayList<>(
                    recentMemories.subList(recentMemories.size() - MAX_RECENT_CHAPTER_MEMORIES, recentMemories.size()));
        }

        // L2：未回收伏笔 + 实体最新状态快照（焦点出场角色优先）
        List<ForeshadowingVO> openForeshadowings = listForeshadowings(work.getId(), ForeshadowingStatus.OPEN.getCode());
        List<EntityStateVO> entityStates = listEntityStates(work.getId());
        Set<Long> focusSet = new HashSet<>(JsonLists.cleanLongs(focusLoreIds));
        if (!focusSet.isEmpty() && entityStates.size() > 1) {
            entityStates = entityStates.stream()
                    .sorted(Comparator.comparingInt(st -> focusSet.contains(st.getLoreEntryId()) ? 0 : 1))
                    .toList();
        }

        // L3：按场景提示词与焦点设定召回历史细节
        List<MemoryRecallHitVO> recallHits = memoryRetriever.recall(work.getId(), sceneHint, focusLoreIds, recallLimit);

        WorkType workType = WorkType.ofOrDefault(work.getWorkType());

        // 若指定了 tokenBudget，按 L0 > L2状态 > L2伏笔 > L1上章尾段 > L1近期记忆 > L3召回 优先级裁剪
        boolean trimmed = false;
        String rendered = renderMarkdownPrompt(work.getTitle(), workType, l0Style, l0Pinned, recentMemories,
                previousTail, openForeshadowings, entityStates, recallHits);
        if (safeBudget != null && estimateTokens(rendered) > safeBudget) {
            trimmed = true;
            BudgetTrimResult budgeted = applyTokenBudget(
                    work.getTitle(), workType, l0Style, l0Pinned, recentMemories,
                    previousTail, openForeshadowings, entityStates, recallHits, safeBudget);
            recentMemories = budgeted.recentMemories;
            previousTail = budgeted.previousTail;
            openForeshadowings = budgeted.openForeshadowings;
            entityStates = budgeted.entityStates;
            recallHits = budgeted.recallHits;
            rendered = budgeted.renderedPrompt;
        }

        WritingContextPackVO pack = new WritingContextPackVO();
        pack.setWorkId(work.getId());
        pack.setWorkTitle(work.getTitle());
        pack.setWorkType(workType.getCode());
        pack.setRetrieverType(memoryRetriever.retrieverType());
        pack.setEstimatedTokens(estimateTokens(rendered));
        pack.setTokenBudget(safeBudget);
        pack.setTrimmedByBudget(trimmed);
        pack.setL0Style(l0Style);
        pack.setL0PinnedLore(l0Pinned);
        pack.setL1RecentMemories(recentMemories);
        pack.setL1PreviousChapterTail(previousTail);
        pack.setL1CurrentChapterTitle(currentChapterTitle);
        pack.setL2OpenForeshadowings(openForeshadowings);
        pack.setL2EntityStates(entityStates);
        pack.setL3RecallHits(recallHits);
        pack.setRenderedPrompt(rendered);

        log.info("写作上下文记忆包已装配, workId={}, retriever={}, memories={}, openForeshadow={}, states={}, recalls={}, estTokens={}, budget={}, trimmed={}",
                work.getId(), pack.getRetrieverType(), recentMemories.size(), openForeshadowings.size(),
                entityStates.size(), recallHits.size(), pack.getEstimatedTokens(), safeBudget, trimmed);
        return pack;
    }

    /**
     * 全量重建指定作品的 L3 向量索引
     */
    @Override
    public Map<String, Object> reindexWorkMemory(Long workId) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        if (vectorIndexer == null) {
            return Map.of("workId", work.getId(), "available", false, "indexedDocs", 0, "indexedChunks", 0);
        }
        return vectorIndexer.reindexWork(work.getId());
    }

    /**
     * 按优先级（L0 硬规则 > L2 实体状态 > L2 伏笔 > L1 上章尾段 > L1 近期摘要 > L3 召回）在 Token 预算内动态裁剪
     */
    private BudgetTrimResult applyTokenBudget(String workTitle,
                                              WorkType workType,
                                              WritingStyleVO style,
                                              List<LoreEntryVO> pinnedLore,
                                              List<ChapterMemoryVO> recentMemories,
                                              String previousTail,
                                              List<ForeshadowingVO> openForeshadowings,
                                              List<EntityStateVO> entityStates,
                                              List<MemoryRecallHitVO> recallHits,
                                              int budget) {
        List<EntityStateVO> keptStates = new ArrayList<>();
        List<ForeshadowingVO> keptShadows = new ArrayList<>();
        String keptTail = null;
        List<ChapterMemoryVO> keptMemories = new ArrayList<>();
        List<MemoryRecallHitVO> keptRecalls = new ArrayList<>();

        // 1. L2 实体状态（焦点角色已排在前面）
        for (EntityStateVO st : entityStates) {
            keptStates.add(st);
            if (estimateTokens(renderMarkdownPrompt(workTitle, workType, style, pinnedLore, keptMemories,
                    keptTail, keptShadows, keptStates, keptRecalls)) > budget) {
                keptStates.removeLast();
                break;
            }
        }

        // 2. L2 未回收伏笔（高优已排在前面）
        for (ForeshadowingVO fs : openForeshadowings) {
            keptShadows.add(fs);
            if (estimateTokens(renderMarkdownPrompt(workTitle, workType, style, pinnedLore, keptMemories,
                    keptTail, keptShadows, keptStates, keptRecalls)) > budget) {
                keptShadows.removeLast();
                break;
            }
        }

        // 3. L1 上一章末尾衔接（若整段超预算则从尾部反推可容纳字符）
        if (StringUtils.hasText(previousTail)) {
            int baseTokens = estimateTokens(renderMarkdownPrompt(workTitle, workType, style, pinnedLore, keptMemories,
                    null, keptShadows, keptStates, keptRecalls));
            int remainTokens = budget - baseTokens - 18;
            if (remainTokens > 40) {
                int maxChars = (int) Math.floor(remainTokens * 1.3);
                if (previousTail.length() <= maxChars) {
                    keptTail = previousTail;
                } else {
                    keptTail = "……" + previousTail.substring(previousTail.length() - maxChars);
                }
            }
        }

        // 4. L1 近期单章记忆卡（优先保留最新章节，保持原有先后顺序）
        for (int i = recentMemories.size() - 1; i >= 0; i--) {
            ChapterMemoryVO candidate = recentMemories.get(i);
            keptMemories.addFirst(candidate);
            if (estimateTokens(renderMarkdownPrompt(workTitle, workType, style, pinnedLore, keptMemories,
                    keptTail, keptShadows, keptStates, keptRecalls)) > budget) {
                keptMemories.removeFirst();
                break;
            }
        }

        // 5. L3 混合 RAG 召回片段（相关度高者优先）
        for (MemoryRecallHitVO hit : recallHits) {
            keptRecalls.add(hit);
            if (estimateTokens(renderMarkdownPrompt(workTitle, workType, style, pinnedLore, keptMemories,
                    keptTail, keptShadows, keptStates, keptRecalls)) > budget) {
                keptRecalls.removeLast();
                break;
            }
        }

        String finalPrompt = renderMarkdownPrompt(workTitle, workType, style, pinnedLore, keptMemories,
                keptTail, keptShadows, keptStates, keptRecalls);
        return new BudgetTrimResult(keptMemories, keptTail, keptShadows, keptStates, keptRecalls, finalPrompt);
    }

    private record BudgetTrimResult(
            List<ChapterMemoryVO> recentMemories,
            String previousTail,
            List<ForeshadowingVO> openForeshadowings,
            List<EntityStateVO> entityStates,
            List<MemoryRecallHitVO> recallHits,
            String renderedPrompt
    ) {
    }

    /**
     * 渲染结构化 Markdown 记忆提示块
     *
     * @param workTitle          作品标题
     * @param style              L0 文风规则
     * @param pinnedLore         L0 固定设定
     * @param recentMemories     L1 近期单章记忆卡
     * @param previousTail       L1 上章衔接尾段
     * @param openForeshadowings L2 未回收伏笔
     * @param entityStates       L2 实体最新状态快照
     * @param recallHits         L3 召回细节片段
     * @return 结构化 Markdown 文本
     */
    private String renderMarkdownPrompt(String workTitle,
                                        WorkType workType,
                                        WritingStyleVO style,
                                        List<LoreEntryVO> pinnedLore,
                                        List<ChapterMemoryVO> recentMemories,
                                        String previousTail,
                                        List<ForeshadowingVO> openForeshadowings,
                                        List<EntityStateVO> entityStates,
                                        List<MemoryRecallHitVO> recallHits) {
        WorkType safeType = workType != null ? workType : WorkType.NOVEL;
        boolean scriptMode = safeType.isStructuredScript();

        StringBuilder sb = new StringBuilder();
        sb.append("# 《").append(workTitle).append("》")
                .append(scriptMode ? "剧本/短剧创作记忆上下文" : "写作记忆上下文")
                .append("（").append(safeType.getLabel()).append("）\n\n");

        sb.append(scriptMode
                ? "## [L0] 剧本/短剧节奏与台词红线\n"
                : (safeType == WorkType.WORLD_IP ? "## [L0] IP 世界观硬规则与创作基调\n" : "## [L0] 文风与常驻硬规则\n"));
        if (StringUtils.hasText(style.getPov())) {
            sb.append("- 叙事视角：").append(style.getPov()).append('\n');
        }
        if (StringUtils.hasText(style.getTenseAndTone())) {
            sb.append("- 语言基调：").append(style.getTenseAndTone()).append('\n');
        }
        if (StringUtils.hasText(style.getPacingRule())) {
            sb.append("- 节奏规范：").append(style.getPacingRule()).append('\n');
        }
        if (style.getTabooRules() != null && !style.getTabooRules().isEmpty()) {
            sb.append("- 忌讳与红线：").append(String.join("；", style.getTabooRules())).append('\n');
        }
        if (StringUtils.hasText(style.getPromptRules())) {
            sb.append("- 补充约束：").append(style.getPromptRules()).append('\n');
        }
        if (!pinnedLore.isEmpty()) {
            sb.append("\n### 核心固定设定\n");
            for (LoreEntryVO lore : pinnedLore) {
                sb.append("- **").append(lore.getName()).append("**（").append(lore.getKind()).append("）：")
                        .append(StringUtils.hasText(lore.getSummary()) ? lore.getSummary() : "详见设定库").append('\n');
            }
        }

        if (!entityStates.isEmpty()) {
            sb.append("\n## [L2] 角色与关键实体当前状态（防吃书真相）\n");
            for (EntityStateVO st : entityStates) {
                sb.append("- **").append(st.getLoreName() != null ? st.getLoreName() : ("#" + st.getLoreEntryId())).append("**：")
                        .append(st.getStatusSummary());
                if (StringUtils.hasText(st.getCurrentLocation())) {
                    sb.append("｜位置：").append(st.getCurrentLocation());
                }
                if (st.getPossessions() != null && !st.getPossessions().isEmpty()) {
                    sb.append("｜持有：").append(String.join("、", st.getPossessions()));
                }
                if (StringUtils.hasText(st.getSecretKnowledge())) {
                    sb.append("｜情报边界：").append(st.getSecretKnowledge());
                }
                sb.append('\n');
            }
        }

        if (!openForeshadowings.isEmpty()) {
            sb.append("\n## [L2] 待回收伏笔账本\n");
            for (ForeshadowingVO fs : openForeshadowings) {
                sb.append("- [").append(fs.getPriority().toUpperCase()).append("] **").append(fs.getTitle()).append("**：")
                        .append(fs.getDetail());
                if (StringUtils.hasText(fs.getPayoffHint())) {
                    sb.append("（计划回收：").append(fs.getPayoffHint()).append("）");
                }
                sb.append('\n');
            }
        }

        if (!recentMemories.isEmpty()) {
            sb.append(scriptMode ? "\n## [L1] 近期分集/分场剧情摘要\n" : "\n## [L1] 近期剧情摘要\n");
            for (ChapterMemoryVO mem : recentMemories) {
                sb.append("- **").append(mem.getChapterTitle() != null ? mem.getChapterTitle() : ("章节 #" + mem.getChapterId()))
                        .append("**：").append(mem.getSummary());
                if (StringUtils.hasText(mem.getEndingHook())) {
                    sb.append(scriptMode ? "（集尾卡点：" : "（章尾钩子：").append(mem.getEndingHook()).append("）");
                }
                sb.append('\n');
            }
        }

        if (StringUtils.hasText(previousTail)) {
            sb.append(scriptMode ? "\n## [L1] 上集/上一场结尾卡点衔接\n" : "\n## [L1] 上一章末尾原文衔接\n")
                    .append(previousTail).append('\n');
        }

        if (!recallHits.isEmpty()) {
            sb.append("\n## [L3] 相关前文细节召回\n");
            for (MemoryRecallHitVO hit : recallHits) {
                sb.append("- **").append(hit.getTitle()).append("**：").append(hit.getSnippet()).append('\n');
            }
        }

        return sb.toString().trim();
    }

    /**
     * 校验伏笔请求基础字段与枚举
     *
     * @param req 伏笔保存请求体
     */
    private void validateForeshadowingRequest(ForeshadowingSaveRequest req) {
        if (req == null || !StringUtils.hasText(req.getTitle()) || !StringUtils.hasText(req.getDetail())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "伏笔标题与详情不能为空");
        }
        if (StringUtils.hasText(req.getStatus()) && !ForeshadowingStatus.isValid(req.getStatus().trim())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "伏笔状态取值不合法");
        }
        if (StringUtils.hasText(req.getPriority()) && !ForeshadowingPriority.isValid(req.getPriority().trim())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "伏笔重要度取值不合法");
        }
    }

    /**
     * 校验章节归属当前作品
     *
     * @param workId    作品ID
     * @param chapterId 章节ID
     * @return 章节实体
     */
    private ScribeChapter requireOwnedChapter(Long workId, Long chapterId) {
        ScribeChapter ch = chapterId == null ? null : chapterMapper.selectOne(
                new LambdaQueryWrapper<ScribeChapter>()
                        .eq(ScribeChapter::getId, chapterId)
                        .eq(ScribeChapter::getWorkId, workId));
        if (ch == null) {
            log.warn("记忆关联章节不存在或跨作品, workId={}, chapterId={}", workId, chapterId);
            throw new BizException(HttpStatus.NOT_FOUND, "关联章节不存在");
        }
        return ch;
    }

    /**
     * 校验设定条目归属当前作品
     *
     * @param workId      作品ID
     * @param loreEntryId 设定条目ID
     * @return 设定条目实体
     */
    private ScribeLoreEntry requireOwnedLore(Long workId, Long loreEntryId) {
        ScribeLoreEntry lore = loreEntryId == null ? null : loreMapper.selectOne(
                new LambdaQueryWrapper<ScribeLoreEntry>()
                        .eq(ScribeLoreEntry::getId, loreEntryId)
                        .eq(ScribeLoreEntry::getWorkId, workId));
        if (lore == null) {
            log.warn("记忆关联设定不存在或跨作品, workId={}, loreEntryId={}", workId, loreEntryId);
            throw new BizException(HttpStatus.NOT_FOUND, "关联设定条目不存在");
        }
        return lore;
    }

    /**
     * 批量校验设定条目ID列表均归属当前作品
     *
     * @param workId  作品ID
     * @param loreIds 设定条目ID列表
     */
    private void ensureLoresOwned(Long workId, List<Long> loreIds) {
        if (loreIds == null || loreIds.isEmpty()) {
            return;
        }
        Long count = loreMapper.selectCount(new LambdaQueryWrapper<ScribeLoreEntry>()
                .eq(ScribeLoreEntry::getWorkId, workId)
                .in(ScribeLoreEntry::getId, loreIds));
        if (count == null || count < loreIds.size()) {
            throw new BizException(HttpStatus.NOT_FOUND, "关联设定条目不存在或不属于当前作品");
        }
    }

    /**
     * 校验伏笔归属当前作品
     *
     * @param workId 作品ID
     * @param id     伏笔ID
     * @return 伏笔实体
     */
    private ScribeForeshadowing requireOwnedForeshadowing(Long workId, Long id) {
        ScribeForeshadowing fs = id == null ? null : foreshadowingMapper.selectOne(
                new LambdaQueryWrapper<ScribeForeshadowing>()
                        .eq(ScribeForeshadowing::getId, id)
                        .eq(ScribeForeshadowing::getWorkId, workId));
        if (fs == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "伏笔记录不存在");
        }
        return fs;
    }

    /**
     * 截取章节末尾原文用于情绪和文笔衔接
     *
     * @param content 章节正文
     * @return 末尾片段或 null
     */
    private static String extractTail(String content) {
        if (!StringUtils.hasText(content)) {
            return null;
        }
        String trimmed = content.trim();
        if (trimmed.length() <= PREVIOUS_TAIL_CHARS) {
            return trimmed;
        }
        return "……" + trimmed.substring(trimmed.length() - PREVIOUS_TAIL_CHARS);
    }

    /**
     * 粗略估算中英混排文本的 Token 数（按中文约 1.4 字符/token 估算）
     *
     * @param text 渲染后的提示文本
     * @return 估算 Token 数
     */
    private static int estimateTokens(String text) {
        if (!StringUtils.hasText(text)) {
            return 0;
        }
        return Math.max(1, (int) Math.ceil(text.length() / 1.4));
    }

    /**
     * 转换文风规则实体为视图
     *
     * @param entity 实体
     * @return 视图
     */
    private WritingStyleVO toStyleVO(ScribeWritingStyle entity) {
        WritingStyleVO vo = new WritingStyleVO();
        vo.setWorkId(entity.getWorkId());
        vo.setPov(entity.getPov());
        vo.setTenseAndTone(entity.getTenseAndTone());
        vo.setPacingRule(entity.getPacingRule());
        vo.setTabooRules(JsonLists.read(entity.getTabooRules()));
        vo.setPromptRules(entity.getPromptRules());
        vo.setUpdateTime(entity.getUpdateTime());
        return vo;
    }

    /**
     * 转换单章记忆卡实体为视图
     *
     * @param entity  记忆卡实体
     * @param chapter 关联章节实体（可为空）
     * @return 视图
     */
    private ChapterMemoryVO toChapterMemoryVO(ScribeChapterMemory entity, ScribeChapter chapter) {
        ChapterMemoryVO vo = new ChapterMemoryVO();
        vo.setWorkId(entity.getWorkId());
        vo.setChapterId(entity.getChapterId());
        vo.setChapterTitle(chapter != null ? chapter.getTitle() : null);
        vo.setSummary(entity.getSummary());
        vo.setKeyEvents(JsonLists.read(entity.getKeyEvents()));
        vo.setFeaturedLoreIds(JsonLists.readLongs(entity.getFeaturedLoreIds()));
        vo.setEndingHook(entity.getEndingHook());
        vo.setSourceRevision(entity.getSourceRevision());
        Long currentRev = chapter != null ? chapter.getRevision() : null;
        vo.setCurrentRevision(currentRev);
        vo.setStale(currentRev != null && entity.getSourceRevision() != null && currentRev > entity.getSourceRevision());
        vo.setUpdateTime(entity.getUpdateTime());
        return vo;
    }

    /**
     * 转换伏笔实体为视图
     *
     * @param entity 实体
     * @return 视图
     */
    private ForeshadowingVO toForeshadowingVO(ScribeForeshadowing entity) {
        ForeshadowingVO vo = new ForeshadowingVO();
        vo.setId(entity.getId());
        vo.setWorkId(entity.getWorkId());
        vo.setTitle(entity.getTitle());
        vo.setDetail(entity.getDetail());
        vo.setStatus(entity.getStatus());
        vo.setPriority(entity.getPriority());
        vo.setPlantedChapterId(entity.getPlantedChapterId());
        vo.setPayoffChapterId(entity.getPayoffChapterId());
        vo.setPayoffHint(entity.getPayoffHint());
        vo.setRelatedLoreIds(JsonLists.readLongs(entity.getRelatedLoreIds()));
        vo.setUpdateTime(entity.getUpdateTime());
        return vo;
    }

    /**
     * 转换实体状态快照为视图
     *
     * @param entity 状态快照实体
     * @param lore   关联设定实体（可为空）
     * @return 视图
     */
    private EntityStateVO toEntityStateVO(ScribeEntityState entity, ScribeLoreEntry lore) {
        EntityStateVO vo = new EntityStateVO();
        vo.setWorkId(entity.getWorkId());
        vo.setLoreEntryId(entity.getLoreEntryId());
        vo.setLoreName(lore != null ? lore.getName() : null);
        vo.setLoreKind(lore != null ? lore.getKind() : null);
        vo.setAsOfChapterId(entity.getAsOfChapterId());
        vo.setCurrentLocation(entity.getCurrentLocation());
        vo.setStatusSummary(entity.getStatusSummary());
        vo.setPossessions(JsonLists.read(entity.getPossessions()));
        vo.setActiveGoals(entity.getActiveGoals());
        vo.setSecretKnowledge(entity.getSecretKnowledge());
        vo.setUpdateTime(entity.getUpdateTime());
        return vo;
    }

    /**
     * 去除首尾空白并将空串规范为 null
     *
     * @param value 原字符串
     * @return 规范化后的字符串或 null
     */
    private static String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
