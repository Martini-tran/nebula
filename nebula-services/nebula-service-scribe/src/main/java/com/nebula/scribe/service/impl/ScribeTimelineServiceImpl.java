package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.TimelineEventSaveRequest;
import com.nebula.scribe.dto.TimelineReorderRequest;
import com.nebula.scribe.entity.ScribeChapter;
import com.nebula.scribe.entity.ScribeLoreEntry;
import com.nebula.scribe.entity.ScribeTimelineEvent;
import com.nebula.scribe.entity.ScribeWork;
import com.nebula.scribe.enums.TimelineTrack;
import com.nebula.scribe.mapper.ScribeChapterMapper;
import com.nebula.scribe.mapper.ScribeLoreEntryMapper;
import com.nebula.scribe.mapper.ScribeTimelineEventMapper;
import com.nebula.scribe.service.ScribeTimelineService;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.util.JsonLists;
import com.nebula.scribe.vo.TimelineEventVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 故事时间线事件服务实现
 * 1. 基于作品归属守卫隔离作者数据，并在写入时校验关联章节与设定条目的同作品归属
 * 2. 新建事件自动按 1000 间隔稀疏分配排序值，支持整表安全重排且不丢失未传入的事件
 *
 * @date: 2026-12-26 17:19:00
 * @author xiangqian
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScribeTimelineServiceImpl implements ScribeTimelineService {

    /**
     * 稀疏排序步长，与卷/章节排序规则保持一致
     */
    private static final int SORT_STEP = 1000;

    /**
     * 时间线事件数据访问接口
     */
    private final ScribeTimelineEventMapper timelineMapper;

    /**
     * 章节数据访问接口，用于校验可选关联章节归属
     */
    private final ScribeChapterMapper chapterMapper;

    /**
     * 设定条目数据访问接口，用于校验涉及设定归属
     */
    private final ScribeLoreEntryMapper loreMapper;

    /**
     * 作品归属校验组件
     */
    private final ScribeWorkGuard workGuard;

    /**
     * 查询作品下全部时间线事件，按 sort_order 升序、主键升序排列
     *
     * @param workId 作品ID
     * @return 时间线事件视图列表
     */
    @Override
    public List<TimelineEventVO> list(Long workId) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        List<ScribeTimelineEvent> records = queryOrderedEvents(work.getId());
        return records.stream().map(this::toVO).toList();
    }

    /**
     * 新建故事时间线事件并追加至当前作品时间线末尾
     *
     * @param workId 作品ID
     * @param req    事件保存请求体
     * @return 新建后的事件视图对象
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public TimelineEventVO create(Long workId, TimelineEventSaveRequest req) {
        validateRequest(req);
        ScribeWork work = workGuard.requireOwnedWork(workId);
        ensureChapterOwnedIfPresent(work.getId(), req.getChapterId());
        List<Long> safeLoreIds = ensureLoreIdsOwned(work.getId(), req.getLoreIds());

        int nextOrder = nextSortOrder(work.getId());
        ScribeTimelineEvent entity = new ScribeTimelineEvent();
        entity.setWorkId(work.getId());
        entity.setTimeLabel(req.getTimeLabel().trim());
        entity.setTitle(req.getTitle().trim());
        entity.setSummary(trimToNull(req.getSummary()));
        entity.setTrack(req.getTrack());
        entity.setChapterId(req.getChapterId());
        entity.setLoreIds(JsonLists.writeLongs(safeLoreIds));
        entity.setSortOrder(nextOrder);
        timelineMapper.insert(entity);

        log.info("时间线事件已创建, eventId={}, workId={}, track={}, sortOrder={}",
                entity.getId(), work.getId(), entity.getTrack(), entity.getSortOrder());
        return toVO(entity);
    }

    /**
     * 修改指定时间线事件（整表单覆盖，显式写入可选字段以支持清空）
     *
     * @param workId  作品ID
     * @param eventId 事件ID
     * @param req     事件保存请求体
     * @return 更新后的事件视图对象
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public TimelineEventVO update(Long workId, Long eventId, TimelineEventSaveRequest req) {
        validateRequest(req);
        ScribeTimelineEvent current = requireOwnedEvent(workId, eventId);
        ensureChapterOwnedIfPresent(current.getWorkId(), req.getChapterId());
        List<Long> safeLoreIds = ensureLoreIdsOwned(current.getWorkId(), req.getLoreIds());

        LambdaUpdateWrapper<ScribeTimelineEvent> wrapper = new LambdaUpdateWrapper<ScribeTimelineEvent>()
                .eq(ScribeTimelineEvent::getId, current.getId())
                .eq(ScribeTimelineEvent::getWorkId, current.getWorkId())
                .set(ScribeTimelineEvent::getTimeLabel, req.getTimeLabel().trim())
                .set(ScribeTimelineEvent::getTitle, req.getTitle().trim())
                .set(ScribeTimelineEvent::getSummary, trimToNull(req.getSummary()))
                .set(ScribeTimelineEvent::getTrack, req.getTrack())
                .set(ScribeTimelineEvent::getChapterId, req.getChapterId())
                .set(ScribeTimelineEvent::getLoreIds, JsonLists.writeLongs(safeLoreIds));
        timelineMapper.update(new ScribeTimelineEvent(), wrapper);

        log.info("时间线事件已更新, eventId={}, workId={}, track={}",
                current.getId(), current.getWorkId(), req.getTrack());
        ScribeTimelineEvent refreshed = timelineMapper.selectById(current.getId());
        return toVO(refreshed != null ? refreshed : current);
    }

    /**
     * 逻辑删除指定时间线事件
     *
     * @param workId  作品ID
     * @param eventId 事件ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long workId, Long eventId) {
        ScribeTimelineEvent current = requireOwnedEvent(workId, eventId);
        ScribeTimelineEvent patch = new ScribeTimelineEvent();
        patch.setId(current.getId());
        patch.setDeleteTime(LocalDateTime.now());
        timelineMapper.updateById(patch);
        timelineMapper.deleteById(current.getId());

        log.info("时间线事件已删除, eventId={}, workId={}", current.getId(), current.getWorkId());
    }

    /**
     * 按目标事件ID序列重排作品下的全部时间线事件，未出现在请求中的既有事件按原顺序追加到末尾
     *
     * @param workId 作品ID
     * @param req    重排请求体
     * @return 重排后的时间线事件视图列表
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<TimelineEventVO> reorder(Long workId, TimelineReorderRequest req) {
        if (req == null || req.getEventIds() == null || req.getEventIds().isEmpty()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "事件ID列表不能为空");
        }
        ScribeWork work = workGuard.requireOwnedWork(workId);
        List<ScribeTimelineEvent> existing = queryOrderedEvents(work.getId());
        if (existing.isEmpty()) {
            return List.of();
        }

        Map<Long, ScribeTimelineEvent> remaining = new LinkedHashMap<>();
        for (ScribeTimelineEvent ev : existing) {
            remaining.put(ev.getId(), ev);
        }

        List<ScribeTimelineEvent> ordered = new ArrayList<>(existing.size());
        for (Long id : JsonLists.cleanLongs(req.getEventIds())) {
            ScribeTimelineEvent matched = remaining.remove(id);
            if (matched != null) {
                ordered.add(matched);
            }
        }
        // 未传入的既有事件保留在末尾，防止误丢顺序
        ordered.addAll(remaining.values());

        int updatedCount = 0;
        for (int i = 0; i < ordered.size(); i++) {
            ScribeTimelineEvent ev = ordered.get(i);
            int targetOrder = (i + 1) * SORT_STEP;
            if (!Objects.equals(ev.getSortOrder(), targetOrder)) {
                ev.setSortOrder(targetOrder);
                ScribeTimelineEvent patch = new ScribeTimelineEvent();
                patch.setId(ev.getId());
                patch.setSortOrder(targetOrder);
                timelineMapper.updateById(patch);
                updatedCount++;
            }
        }

        log.info("故事时间线已重排, workId={}, total={}, updated={}", work.getId(), ordered.size(), updatedCount);
        return ordered.stream().map(this::toVO).toList();
    }

    /**
     * 查询作品下有序的时间线事件实体列表
     *
     * @param workId 作品ID
     * @return 有序实体列表
     */
    private List<ScribeTimelineEvent> queryOrderedEvents(Long workId) {
        return timelineMapper.selectList(new LambdaQueryWrapper<ScribeTimelineEvent>()
                .eq(ScribeTimelineEvent::getWorkId, workId)
                .orderByAsc(ScribeTimelineEvent::getSortOrder)
                .orderByAsc(ScribeTimelineEvent::getId));
    }

    /**
     * 计算当前作品时间线末尾的下一个稀疏排序值
     *
     * @param workId 作品ID
     * @return 下一个排序值
     */
    private int nextSortOrder(Long workId) {
        List<ScribeTimelineEvent> existing = timelineMapper.selectList(
                new LambdaQueryWrapper<ScribeTimelineEvent>()
                        .select(ScribeTimelineEvent::getSortOrder)
                        .eq(ScribeTimelineEvent::getWorkId, workId)
                        .orderByDesc(ScribeTimelineEvent::getSortOrder));
        int maxOrder = existing.stream()
                .map(ScribeTimelineEvent::getSortOrder)
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .max()
                .orElse(0);
        return maxOrder + SORT_STEP;
    }

    /**
     * 校验时间线事件请求必填项与故事线取值
     *
     * @param req 请求体
     */
    private void validateRequest(TimelineEventSaveRequest req) {
        if (req == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请求参数不能为空");
        }
        if (!StringUtils.hasText(req.getTimeLabel())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "故事内时间不能为空");
        }
        if (!StringUtils.hasText(req.getTitle())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "事件标题不能为空");
        }
        if (!TimelineTrack.isValid(req.getTrack())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "故事线类型取值不合法");
        }
    }

    /**
     * 校验事件归属于当前作者的作品
     *
     * @param workId  作品ID
     * @param eventId 事件ID
     * @return 校验通过的事件实体
     */
    private ScribeTimelineEvent requireOwnedEvent(Long workId, Long eventId) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        ScribeTimelineEvent event = eventId == null ? null : timelineMapper.selectOne(
                new LambdaQueryWrapper<ScribeTimelineEvent>()
                        .eq(ScribeTimelineEvent::getId, eventId)
                        .eq(ScribeTimelineEvent::getWorkId, work.getId()));
        if (event == null) {
            log.warn("时间线事件不存在或无权访问, workId={}, eventId={}", work.getId(), eventId);
            throw new BizException(HttpStatus.NOT_FOUND, "时间线事件不存在");
        }
        return event;
    }

    /**
     * 若传入关联章节ID，校验该章节属于当前作品
     *
     * @param workId    作品ID
     * @param chapterId 关联章节ID
     */
    private void ensureChapterOwnedIfPresent(Long workId, Long chapterId) {
        if (chapterId == null) {
            return;
        }
        Long count = chapterMapper.selectCount(new LambdaQueryWrapper<ScribeChapter>()
                .eq(ScribeChapter::getId, chapterId)
                .eq(ScribeChapter::getWorkId, workId));
        if (count == null || count <= 0L) {
            log.warn("时间线关联章节不存在或不属于当前作品, workId={}, chapterId={}", workId, chapterId);
            throw new BizException(HttpStatus.NOT_FOUND, "关联章节不存在");
        }
    }

    /**
     * 清洗并校验涉及的设定条目ID均属于当前作品
     *
     * @param workId  作品ID
     * @param loreIds 原始设定条目ID列表
     * @return 清洗去重后的有效设定ID列表
     */
    private List<Long> ensureLoreIdsOwned(Long workId, List<Long> loreIds) {
        List<Long> cleaned = JsonLists.cleanLongs(loreIds);
        if (cleaned.isEmpty()) {
            return List.of();
        }
        Long matched = loreMapper.selectCount(new LambdaQueryWrapper<ScribeLoreEntry>()
                .eq(ScribeLoreEntry::getWorkId, workId)
                .in(ScribeLoreEntry::getId, cleaned));
        if (matched == null || matched < cleaned.size()) {
            log.warn("时间线关联设定条目包含无效或跨作品ID, workId={}, requested={}", workId, cleaned.size());
            throw new BizException(HttpStatus.BAD_REQUEST, "存在无效的关联设定条目");
        }
        return cleaned;
    }

    /**
     * 去除首尾空白并将空字符串规范为 null
     *
     * @param value 原始字符串
     * @return 规范化后的字符串或 null
     */
    private static String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    /**
     * 将时间线实体转换为响应视图对象
     *
     * @param entity 数据库表实体
     * @return 响应视图对象
     */
    private TimelineEventVO toVO(ScribeTimelineEvent entity) {
        TimelineEventVO vo = new TimelineEventVO();
        vo.setId(entity.getId());
        vo.setWorkId(entity.getWorkId());
        vo.setTimeLabel(entity.getTimeLabel());
        vo.setTitle(entity.getTitle());
        vo.setSummary(entity.getSummary());
        vo.setTrack(entity.getTrack());
        vo.setChapterId(entity.getChapterId());
        vo.setLoreIds(JsonLists.readLongs(entity.getLoreIds()));
        vo.setSortOrder(entity.getSortOrder());
        vo.setUpdateTime(entity.getUpdateTime());
        return vo;
    }
}
