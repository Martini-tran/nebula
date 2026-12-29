package com.nebula.scribe.memory;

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
import com.nebula.scribe.mapper.ScribeWritingStyleMapper;
import com.nebula.scribe.mcp.protocol.ScribeMcpTelemetry;
import com.nebula.scribe.service.ScribeLoreService;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.service.impl.ScribeMemoryServiceImpl;
import com.nebula.scribe.vo.MemoryRecallHitVO;
import com.nebula.scribe.vo.WritingContextPackVO;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 上下文 Token 预算裁剪与 MCP 调用观测单元测试
 */
class ScribeMemoryBudgetAndTelemetryTest {

    @Test
    void shouldTrimLowerPriorityMemoryLayersWhenExceedingTokenBudget() {
        ScribeWritingStyleMapper styleMapper = mock(ScribeWritingStyleMapper.class);
        ScribeChapterMemoryMapper chapterMemoryMapper = mock(ScribeChapterMemoryMapper.class);
        ScribeForeshadowingMapper foreshadowingMapper = mock(ScribeForeshadowingMapper.class);
        ScribeEntityStateMapper entityStateMapper = mock(ScribeEntityStateMapper.class);
        ScribeChapterMapper chapterMapper = mock(ScribeChapterMapper.class);
        ScribeLoreEntryMapper loreMapper = mock(ScribeLoreEntryMapper.class);
        ScribeLoreService loreService = mock(ScribeLoreService.class);
        ScribeMemoryRetriever retriever = mock(ScribeMemoryRetriever.class);
        ScribeWorkGuard workGuard = mock(ScribeWorkGuard.class);

        ScribeWork work = new ScribeWork();
        work.setId(1L);
        work.setTitle("青冥剑歌");
        when(workGuard.requireOwnedWork(1L)).thenReturn(work);

        ScribeWritingStyle style = new ScribeWritingStyle();
        style.setWorkId(1L);
        style.setPov("第三人称有限视角");
        style.setTenseAndTone("克制冷峻");
        when(styleMapper.selectOne(any())).thenReturn(style);
        when(loreService.list(1L, null)).thenReturn(List.of());

        // 构造 8 章较长单章记忆卡 + 较长上一章正文
        List<ScribeChapter> chapters = new ArrayList<>();
        List<ScribeChapterMemory> memories = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            ScribeChapter ch = new ScribeChapter();
            ch.setId((long) i);
            ch.setWorkId(1L);
            ch.setTitle("第" + i + "章 风起青萍");
            ch.setSortOrder(i * 100);
            ch.setContent("沈砚踏入古刹，雨声渐密。".repeat(40));
            chapters.add(ch);

            ScribeChapterMemory mem = new ScribeChapterMemory();
            mem.setId((long) i);
            mem.setWorkId(1L);
            mem.setChapterId((long) i);
            mem.setSummary("第" + i + "章摘要：" + "主角在迷雾谷探查旧案并遭遇暗桩埋伏，最终发现宗门长老留下的密信线索。".repeat(3));
            memories.add(mem);
        }
        when(chapterMapper.selectList(any())).thenReturn(chapters);
        when(chapterMemoryMapper.selectList(any())).thenReturn(memories);

        ScribeForeshadowing fs = new ScribeForeshadowing();
        fs.setId(10L);
        fs.setWorkId(1L);
        fs.setTitle("断玉秘密");
        fs.setDetail("玉佩内部封存着师门禁术残片。");
        fs.setStatus("open");
        fs.setPriority("high");
        when(foreshadowingMapper.selectList(any())).thenReturn(List.of(fs));

        ScribeLoreEntry lore = new ScribeLoreEntry();
        lore.setId(50L);
        lore.setWorkId(1L);
        lore.setName("沈砚");
        lore.setKind("character");
        when(loreMapper.selectList(any())).thenReturn(List.of(lore));

        ScribeEntityState st = new ScribeEntityState();
        st.setId(1L);
        st.setWorkId(1L);
        st.setLoreEntryId(50L);
        st.setStatusSummary("右臂负伤，灵力受限");
        st.setCurrentLocation("幽谷古刹");
        when(entityStateMapper.selectList(any())).thenReturn(List.of(st));

        List<MemoryRecallHitVO> hits = new ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            MemoryRecallHitVO hit = new MemoryRecallHitVO();
            hit.setSourceType("chapter_excerpt");
            hit.setSourceId(String.valueOf(i));
            hit.setTitle("原文细节 · 第" + i + "章");
            hit.setSnippet("长篇细节片段内容。".repeat(15));
            hit.setScore(1.0 / i);
            hits.add(hit);
        }
        when(retriever.retrieverType()).thenReturn("hybrid_rag");
        when(retriever.recall(any(), any(), any(), anyInt())).thenReturn(hits);

        ScribeMemoryServiceImpl service = new ScribeMemoryServiceImpl(
                styleMapper, chapterMemoryMapper, foreshadowingMapper, entityStateMapper,
                chapterMapper, loreMapper, loreService, retriever, workGuard);

        WritingContextPackVO fullPack = service.assembleWritingContext(1L, 8L, "古刹暗桩", List.of(50L), 6, null);
        WritingContextPackVO budgetedPack = service.assembleWritingContext(1L, 8L, "古刹暗桩", List.of(50L), 6, 500);

        assertTrue(fullPack.getEstimatedTokens() > 500, "未裁剪前应超过 500 Token");
        assertTrue(Boolean.TRUE.equals(budgetedPack.getTrimmedByBudget()), "应标记触发了预算裁剪");
        assertEquals(500, budgetedPack.getTokenBudget());
        assertTrue(budgetedPack.getEstimatedTokens() <= 500, "裁剪后估算 Token 必须控制在预算 500 以内");
        assertTrue(budgetedPack.getRenderedPrompt().contains("[L0]"), "L0 文风硬规则必须保留");
        assertEquals(1, budgetedPack.getL2EntityStates().size(), "高优 L2 焦点角色状态应优先保留");
        assertTrue(budgetedPack.getL1RecentMemories().size() < fullPack.getL1RecentMemories().size()
                        || budgetedPack.getL3RecallHits().size() < fullPack.getL3RecallHits().size(),
                "低优先级 L1/L3 项应按预算被裁剪");
    }

    @Test
    void shouldRecordMcpTelemetrySnapshot() {
        ScribeMcpTelemetry telemetry = new ScribeMcpTelemetry();
        telemetry.record("get_writing_context", true, 42, 2800, null);
        telemetry.record("search_work_memory", true, 18, 700, null);
        telemetry.record("search_work_memory", false, 5, 28, "workId 不能为空");

        Map<String, Object> snap = telemetry.snapshot(10);
        assertEquals(3L, snap.get("totalCalls"));
        assertEquals(1L, snap.get("totalErrors"));
        assertTrue((Long) snap.get("totalEstimatedTokens") > 2000L);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> tools = (List<Map<String, Object>>) snap.get("tools");
        assertEquals(2, tools.size());
        assertEquals("search_work_memory", tools.getFirst().get("tool"));
        assertEquals(2L, tools.getFirst().get("calls"));
        assertEquals(1L, tools.getFirst().get("errors"));
    }
}
