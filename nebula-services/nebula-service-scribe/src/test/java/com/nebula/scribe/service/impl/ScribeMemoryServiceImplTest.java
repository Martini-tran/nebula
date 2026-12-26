package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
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
import com.nebula.scribe.mapper.ScribeChapterMapper;
import com.nebula.scribe.mapper.ScribeChapterMemoryMapper;
import com.nebula.scribe.mapper.ScribeEntityStateMapper;
import com.nebula.scribe.mapper.ScribeForeshadowingMapper;
import com.nebula.scribe.mapper.ScribeLoreEntryMapper;
import com.nebula.scribe.mapper.ScribeWorkMapper;
import com.nebula.scribe.mapper.ScribeWritingStyleMapper;
import com.nebula.scribe.memory.KeywordScribeMemoryRetriever;
import com.nebula.scribe.service.ScribeLoreService;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.vo.ChapterMemoryVO;
import com.nebula.scribe.vo.EntityStateVO;
import com.nebula.scribe.vo.ForeshadowingVO;
import com.nebula.scribe.vo.LoreEntryVO;
import com.nebula.scribe.vo.MemoryRecallHitVO;
import com.nebula.scribe.vo.WritingContextPackVO;
import com.nebula.scribe.vo.WritingStyleVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 长篇小说 4 层记忆服务与 L3 召回器单元测试
 * 1. 验证 L0 文风保存、L1 单章记忆卡修订号同步与过期判断、L2 伏笔排序与实体状态防跨作品校验
 * 2. 验证 L3 关键词召回与 4 层写作上下文包装配（含防剧透截断与 Markdown 渲染）
 *
 * @date: 2026-12-26 18:15:00
 * @author xiangqian
 */
class ScribeMemoryServiceImplTest {

    private ScribeWritingStyleMapper styleMapper;
    private ScribeChapterMemoryMapper chapterMemoryMapper;
    private ScribeForeshadowingMapper foreshadowingMapper;
    private ScribeEntityStateMapper entityStateMapper;
    private ScribeChapterMapper chapterMapper;
    private ScribeLoreEntryMapper loreMapper;
    private ScribeWorkMapper workMapper;
    private ScribeLoreService loreService;
    private ScribeMemoryServiceImpl service;

    /**
     * 初始化 MyBatis-Plus 表元数据
     */
    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ScribeWork.class);
        TableInfoHelper.initTableInfo(assistant, ScribeChapter.class);
        TableInfoHelper.initTableInfo(assistant, ScribeLoreEntry.class);
        TableInfoHelper.initTableInfo(assistant, ScribeWritingStyle.class);
        TableInfoHelper.initTableInfo(assistant, ScribeChapterMemory.class);
        TableInfoHelper.initTableInfo(assistant, ScribeForeshadowing.class);
        TableInfoHelper.initTableInfo(assistant, ScribeEntityState.class);
    }

    /**
     * 每个用例前初始化作者上下文与桩对象
     */
    @BeforeEach
    void setUp() {
        styleMapper = mock(ScribeWritingStyleMapper.class);
        chapterMemoryMapper = mock(ScribeChapterMemoryMapper.class);
        foreshadowingMapper = mock(ScribeForeshadowingMapper.class);
        entityStateMapper = mock(ScribeEntityStateMapper.class);
        chapterMapper = mock(ScribeChapterMapper.class);
        loreMapper = mock(ScribeLoreEntryMapper.class);
        workMapper = mock(ScribeWorkMapper.class);
        loreService = mock(ScribeLoreService.class);

        KeywordScribeMemoryRetriever retriever = new KeywordScribeMemoryRetriever(
                loreMapper, chapterMemoryMapper, foreshadowingMapper, entityStateMapper, chapterMapper);
        service = new ScribeMemoryServiceImpl(
                styleMapper, chapterMemoryMapper, foreshadowingMapper, entityStateMapper,
                chapterMapper, loreMapper, loreService, retriever, new ScribeWorkGuard(workMapper));

        UserContext.set(42L, "author", Collections.emptyList(), Collections.emptyList());
        ScribeWork work = new ScribeWork();
        work.setId(7L);
        work.setUserId(42L);
        work.setTitle("霜降镇妖录");
        when(workMapper.selectOne(any(Wrapper.class))).thenReturn(work);
    }

    /**
     * 清理作者上下文
     */
    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    /**
     * 验证 L0 文风保存自动清洗红线列表
     */
    @Test
    void saveWritingStyleCleansTabooRules() {
        when(styleMapper.selectOne(any(Wrapper.class))).thenReturn(null);
        WritingStyleSaveRequest req = new WritingStyleSaveRequest();
        req.setPov("第三人称限知");
        req.setTenseAndTone("冷峻古风白描");
        req.setTabooRules(List.of("禁止现代网络热词", " 禁止现代网络热词 ", "禁止主角无故降智"));

        WritingStyleVO vo = service.saveWritingStyle(7L, req);

        verify(styleMapper).insert(any(ScribeWritingStyle.class));
        assertEquals("第三人称限知", vo.getPov());
        assertEquals(List.of("禁止现代网络热词", "禁止主角无故降智"), vo.getTabooRules());
    }

    /**
     * 验证 L1 单章记忆卡自动记录章节修订号，且正文修订号前进后标记 stale=true
     */
    @Test
    void chapterMemoryTracksRevisionStaleness() {
        ScribeChapter ch = new ScribeChapter();
        ch.setId(101L);
        ch.setWorkId(7L);
        ch.setTitle("第1章 雨夜来客");
        ch.setRevision(3L);
        when(chapterMapper.selectOne(any(Wrapper.class))).thenReturn(ch);
        when(chapterMemoryMapper.selectOne(any(Wrapper.class))).thenReturn(null);

        ChapterMemorySaveRequest req = new ChapterMemorySaveRequest();
        req.setSummary("沈砚在旧当铺击退刺客并缴获半枚镇妖令。");
        req.setEndingHook("窗台发现朝外的半只湿脚印");

        ChapterMemoryVO saved = service.saveChapterMemory(7L, 101L, req);
        assertEquals(3L, saved.getSourceRevision());
        assertFalse(saved.getStale());

        // 模拟正文推进到修订号 4，检查 listChapterMemories 标出 stale=true
        ch.setRevision(4L);
        ScribeChapterMemory stored = new ScribeChapterMemory();
        stored.setWorkId(7L);
        stored.setChapterId(101L);
        stored.setSummary(req.getSummary());
        stored.setSourceRevision(3L);
        when(chapterMemoryMapper.selectList(any(Wrapper.class))).thenReturn(List.of(stored));
        when(chapterMapper.selectList(any(Wrapper.class))).thenReturn(List.of(ch));

        List<ChapterMemoryVO> list = service.listChapterMemories(7L);
        assertEquals(1, list.size());
        assertTrue(list.getFirst().getStale());
    }

    /**
     * 验证 L2 伏笔列表按未回收优先及高/中/低重要度排序，非法状态被拦截
     */
    @Test
    void foreshadowingsSortOpenHighFirstAndRejectBadStatus() {
        ScribeForeshadowing paid = new ScribeForeshadowing();
        paid.setId(1L);
        paid.setWorkId(7L);
        paid.setTitle("已回收伏笔");
        paid.setStatus("paid_off");
        paid.setPriority("high");

        ScribeForeshadowing openLow = new ScribeForeshadowing();
        openLow.setId(2L);
        openLow.setWorkId(7L);
        openLow.setTitle("次要伏笔");
        openLow.setStatus("open");
        openLow.setPriority("low");

        ScribeForeshadowing openHigh = new ScribeForeshadowing();
        openHigh.setId(3L);
        openHigh.setWorkId(7L);
        openHigh.setTitle("核心大坑");
        openHigh.setStatus("open");
        openHigh.setPriority("high");

        when(foreshadowingMapper.selectList(any(Wrapper.class))).thenReturn(List.of(paid, openLow, openHigh));
        List<ForeshadowingVO> list = service.listForeshadowings(7L, null);
        assertEquals(List.of(3L, 2L, 1L), list.stream().map(ForeshadowingVO::getId).toList());

        ForeshadowingSaveRequest bad = new ForeshadowingSaveRequest();
        bad.setTitle("t");
        bad.setDetail("d");
        bad.setStatus("invalid_status");
        BizException ex = assertThrows(BizException.class, () -> service.createForeshadowing(7L, bad));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getCode());
    }

    /**
     * 验证 4 层写作上下文装配与 L3 关键词召回结果渲染完整
     */
    @Test
    void assembleWritingContextCombinesAllFourLayers() {
        ScribeWritingStyle style = new ScribeWritingStyle();
        style.setWorkId(7L);
        style.setPov("第三人称限知");
        when(styleMapper.selectOne(any(Wrapper.class))).thenReturn(style);

        LoreEntryVO pinned = new LoreEntryVO();
        pinned.setId(1L);
        pinned.setName("沈砚");
        pinned.setKind("character");
        pinned.setSummary("城南捕快");
        pinned.setPinned(true);
        when(loreService.list(7L, null)).thenReturn(List.of(pinned));
        when(loreService.detail(7L, 1L)).thenReturn(pinned);

        ScribeLoreEntry loreEntity = new ScribeLoreEntry();
        loreEntity.setId(1L);
        loreEntity.setWorkId(7L);
        loreEntity.setName("沈砚");
        loreEntity.setKind("character");
        when(loreMapper.selectList(any(Wrapper.class))).thenReturn(List.of(loreEntity));

        ScribeChapter ch1 = new ScribeChapter();
        ch1.setId(101L);
        ch1.setWorkId(7L);
        ch1.setTitle("第1章 雨夜");
        ch1.setContent("沈砚拔出断刀，刀身第三道刻痕在雷光中发亮。");
        ch1.setRevision(1L);
        ScribeChapter ch2 = new ScribeChapter();
        ch2.setId(102L);
        ch2.setWorkId(7L);
        ch2.setTitle("第2章 暗巷");
        ch2.setRevision(1L);
        when(chapterMapper.selectList(any(Wrapper.class))).thenReturn(List.of(ch1, ch2));

        ScribeChapterMemory mem1 = new ScribeChapterMemory();
        mem1.setWorkId(7L);
        mem1.setChapterId(101L);
        mem1.setSummary("雨夜交锋，断刀首次显露异象。");
        mem1.setSourceRevision(1L);
        when(chapterMemoryMapper.selectList(any(Wrapper.class))).thenReturn(List.of(mem1));

        ScribeForeshadowing fs = new ScribeForeshadowing();
        fs.setId(9L);
        fs.setWorkId(7L);
        fs.setTitle("断刀刻痕来源");
        fs.setDetail("第三道刻痕与十年前灭门案有关");
        fs.setStatus("open");
        fs.setPriority("high");
        when(foreshadowingMapper.selectList(any(Wrapper.class))).thenReturn(List.of(fs));

        ScribeEntityState st = new ScribeEntityState();
        st.setId(5L);
        st.setWorkId(7L);
        st.setLoreEntryId(1L);
        st.setStatusSummary("左肩轻伤，持断刀");
        when(entityStateMapper.selectList(any(Wrapper.class))).thenReturn(List.of(st));

        WritingContextPackVO pack = service.assembleWritingContext(7L, 102L, "断刀刻痕 沈砚", List.of(1L), 5);

        assertEquals("keyword", pack.getRetrieverType());
        assertEquals("第2章 暗巷", pack.getL1CurrentChapterTitle());
        assertTrue(pack.getL1PreviousChapterTail().contains("断刀"));
        assertEquals(1, pack.getL2OpenForeshadowings().size());
        assertEquals(1, pack.getL2EntityStates().size());
        assertFalse(pack.getL3RecallHits().isEmpty());
        assertTrue(pack.getRenderedPrompt().contains("[L0]"));
        assertTrue(pack.getRenderedPrompt().contains("[L2] 角色与关键实体当前状态"));
        assertTrue(pack.getRenderedPrompt().contains("断刀刻痕来源"));

        List<MemoryRecallHitVO> hits = service.searchMemory(7L, "断刀", List.of(1L), 5);
        assertFalse(hits.isEmpty());
    }

    /**
     * 验证保存实体状态快照时正确关联设定条目名称
     */
    @Test
    void saveEntityStatePersistsSnapshot() {
        ScribeLoreEntry lore = new ScribeLoreEntry();
        lore.setId(1L);
        lore.setWorkId(7L);
        lore.setName("沈砚");
        lore.setKind("character");
        when(loreMapper.selectOne(any(Wrapper.class))).thenReturn(lore);
        when(entityStateMapper.selectOne(any(Wrapper.class))).thenReturn(null);

        EntityStateSaveRequest req = new EntityStateSaveRequest();
        req.setCurrentLocation("城南旧当铺");
        req.setStatusSummary("左臂包扎，身份尚未暴露");
        req.setPossessions(List.of("断刀", "半枚镇妖令"));

        EntityStateVO vo = service.saveEntityState(7L, 1L, req);

        verify(entityStateMapper).insert(any(ScribeEntityState.class));
        assertEquals("沈砚", vo.getLoreName());
        assertEquals(List.of("断刀", "半枚镇妖令"), vo.getPossessions());
    }
}
