package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.TimelineEventSaveRequest;
import com.nebula.scribe.dto.TimelineReorderRequest;
import com.nebula.scribe.entity.ScribeChapter;
import com.nebula.scribe.entity.ScribeLoreEntry;
import com.nebula.scribe.entity.ScribeTimelineEvent;
import com.nebula.scribe.entity.ScribeWork;
import com.nebula.scribe.mapper.ScribeChapterMapper;
import com.nebula.scribe.mapper.ScribeLoreEntryMapper;
import com.nebula.scribe.mapper.ScribeTimelineEventMapper;
import com.nebula.scribe.mapper.ScribeWorkMapper;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.vo.TimelineEventVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 故事时间线服务单元测试
 * 1. 验证事件新建排序步长、关联章节与设定校验、整表单修改、逻辑删除以及安全重排逻辑
 *
 * @date: 2026-12-26 17:21:00
 * @author xiangqian
 */
class ScribeTimelineServiceImplTest {

    /**
     * 模拟时间线事件 Mapper
     */
    private ScribeTimelineEventMapper timelineMapper;

    /**
     * 模拟章节 Mapper
     */
    private ScribeChapterMapper chapterMapper;

    /**
     * 模拟设定条目 Mapper
     */
    private ScribeLoreEntryMapper loreMapper;

    /**
     * 模拟作品 Mapper
     */
    private ScribeWorkMapper workMapper;

    /**
     * 被测时间线服务实例
     */
    private ScribeTimelineServiceImpl service;

    /**
     * 初始化 MyBatis-Plus 实体元数据，支持 LambdaWrapper 解析
     */
    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ScribeWork.class);
        TableInfoHelper.initTableInfo(assistant, ScribeChapter.class);
        TableInfoHelper.initTableInfo(assistant, ScribeLoreEntry.class);
        TableInfoHelper.initTableInfo(assistant, ScribeTimelineEvent.class);
    }

    /**
     * 初始化作者上下文与所属作品桩数据
     */
    @BeforeEach
    void setUp() {
        timelineMapper = mock(ScribeTimelineEventMapper.class);
        chapterMapper = mock(ScribeChapterMapper.class);
        loreMapper = mock(ScribeLoreEntryMapper.class);
        workMapper = mock(ScribeWorkMapper.class);
        service = new ScribeTimelineServiceImpl(
                timelineMapper, chapterMapper, loreMapper, new ScribeWorkGuard(workMapper));

        UserContext.set(42L, "author", Collections.emptyList(), Collections.emptyList());
        ScribeWork work = new ScribeWork();
        work.setId(7L);
        work.setUserId(42L);
        when(workMapper.selectOne(any(Wrapper.class))).thenReturn(work);
        when(chapterMapper.selectCount(any(Wrapper.class))).thenReturn(1L);
        when(loreMapper.selectCount(any(Wrapper.class))).thenReturn(2L);
        doAnswer(inv -> {
            inv.<ScribeTimelineEvent>getArgument(0).setId(300L);
            return 1;
        }).when(timelineMapper).insert(any(ScribeTimelineEvent.class));
    }

    /**
     * 清理作者上下文
     */
    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    /**
     * 构造带排序值的时间线实体样本
     *
     * @param id        事件ID
     * @param sortOrder 排序值
     * @return 实体样本
     */
    private static ScribeTimelineEvent event(long id, int sortOrder) {
        ScribeTimelineEvent e = new ScribeTimelineEvent();
        e.setId(id);
        e.setWorkId(7L);
        e.setTimeLabel("永历三年");
        e.setTitle("事件" + id);
        e.setTrack("main");
        e.setSortOrder(sortOrder);
        return e;
    }

    /**
     * 验证新建事件自动按最大排序值加 1000 并去重 loreIds
     */
    @Test
    void createAppendsSortOrderAndCleansLoreIds() {
        when(timelineMapper.selectList(any(Wrapper.class))).thenReturn(List.of(event(1L, 2000)));

        TimelineEventSaveRequest req = new TimelineEventSaveRequest();
        req.setTimeLabel("  今秋 · 子时落雨 ");
        req.setTitle("  鼓楼漏更 ");
        req.setSummary("  少敲一记更鼓 ");
        req.setTrack("main");
        req.setChapterId(1001L);
        req.setLoreIds(List.of(1L, 3L, 1L));

        TimelineEventVO vo = service.create(7L, req);

        ArgumentCaptor<ScribeTimelineEvent> captor = ArgumentCaptor.forClass(ScribeTimelineEvent.class);
        verify(timelineMapper).insert(captor.capture());
        ScribeTimelineEvent saved = captor.getValue();
        assertEquals(3000, saved.getSortOrder());
        assertEquals("今秋 · 子时落雨", saved.getTimeLabel());
        assertEquals("鼓楼漏更", saved.getTitle());
        assertEquals("[1,3]", saved.getLoreIds());

        assertEquals(300L, vo.getId());
        assertEquals(List.of(1L, 3L), vo.getLoreIds());
    }

    /**
     * 验证关联章节不属于当前作品时拒绝创建并返回 404
     */
    @Test
    void createRejectsForeignChapter() {
        when(chapterMapper.selectCount(any(Wrapper.class))).thenReturn(0L);
        TimelineEventSaveRequest req = new TimelineEventSaveRequest();
        req.setTimeLabel("三年前");
        req.setTitle("断刀之夜");
        req.setTrack("flashback");
        req.setChapterId(9999L);

        BizException ex = assertThrows(BizException.class, () -> service.create(7L, req));
        assertEquals(HttpStatus.NOT_FOUND, ex.getCode());
        verify(timelineMapper, never()).insert(any(ScribeTimelineEvent.class));
    }

    /**
     * 验证重排按目标序列重新分配 1000 步长，并把未列出的既有事件保留在末尾
     */
    @Test
    void reorderUpdatesSortOrderAndPreservesUnmentionedEvents() {
        ScribeTimelineEvent e1 = event(1L, 1000);
        ScribeTimelineEvent e2 = event(2L, 2000);
        ScribeTimelineEvent e3 = event(3L, 3000);
        when(timelineMapper.selectList(any(Wrapper.class))).thenReturn(List.of(e1, e2, e3));

        TimelineReorderRequest req = new TimelineReorderRequest();
        req.setEventIds(List.of(2L, 1L));

        List<TimelineEventVO> ordered = service.reorder(7L, req);

        assertEquals(List.of(2L, 1L, 3L), ordered.stream().map(TimelineEventVO::getId).toList());
        assertEquals(List.of(1000, 2000, 3000), ordered.stream().map(TimelineEventVO::getSortOrder).toList());
    }

    /**
     * 验证删除先写入删除时间再逻辑删除
     */
    @Test
    void deleteSetsDeleteTimeThenLogicallyDeletes() {
        ScribeTimelineEvent existing = event(12L, 1000);
        when(timelineMapper.selectOne(any(Wrapper.class))).thenReturn(existing);

        service.delete(7L, 12L);

        InOrder order = inOrder(timelineMapper);
        ArgumentCaptor<ScribeTimelineEvent> captor = ArgumentCaptor.forClass(ScribeTimelineEvent.class);
        order.verify(timelineMapper).updateById(captor.capture());
        order.verify(timelineMapper).deleteById(12L);
        assertNotNull(captor.getValue().getDeleteTime());
    }
}
