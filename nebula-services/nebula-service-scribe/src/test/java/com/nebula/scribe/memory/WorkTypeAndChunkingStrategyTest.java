package com.nebula.scribe.memory;

import com.nebula.scribe.entity.ScribeChapter;
import com.nebula.scribe.entity.ScribeChapterMemory;
import com.nebula.scribe.entity.ScribeWork;
import com.nebula.scribe.entity.ScribeWritingStyle;
import com.nebula.scribe.enums.WorkModule;
import com.nebula.scribe.enums.WorkType;
import com.nebula.scribe.mapper.ScribeChapterMapper;
import com.nebula.scribe.mapper.ScribeChapterMemoryMapper;
import com.nebula.scribe.mapper.ScribeEntityStateMapper;
import com.nebula.scribe.mapper.ScribeForeshadowingMapper;
import com.nebula.scribe.mapper.ScribeLoreEntryMapper;
import com.nebula.scribe.mapper.ScribeWritingStyleMapper;
import com.nebula.scribe.service.ScribeLoreService;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.service.impl.ScribeMemoryServiceImpl;
import com.nebula.scribe.vo.WritingContextPackVO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 作品形态（novel/script/short_drama/world_ip）、能力模块与策略切块/上下文渲染测试
 */
class WorkTypeAndChunkingStrategyTest {

    @Test
    void shouldResolveWorkTypeDefaultsAndModules() {
        assertEquals(WorkType.NOVEL, WorkType.ofOrDefault(null));
        assertEquals(WorkType.NOVEL, WorkType.ofOrDefault("unknown"));
        assertTrue(WorkType.SCRIPT.isStructuredScript());
        assertTrue(WorkType.SHORT_DRAMA.isStructuredScript());
        assertFalse(WorkType.NOVEL.isStructuredScript());
        assertFalse(WorkType.WORLD_IP.isStructuredScript());

        List<String> novelDefaults = WorkModule.resolveOrDefault(null, WorkType.NOVEL);
        assertTrue(novelDefaults.contains("memory"));
        assertFalse(novelDefaults.contains("storyboard"));

        List<String> dramaDefaults = WorkModule.resolveOrDefault(null, WorkType.SHORT_DRAMA);
        assertTrue(dramaDefaults.contains("casting"));
        assertTrue(dramaDefaults.contains("storyboard"));
        assertTrue(dramaDefaults.contains("canvas"));
    }

    @Test
    void shouldChunkScriptBySceneHeadersAtomically() {
        String script = """
                第1场 夜 内 沈府书房
                人物：沈砚、管家
                沈砚：（猛拍桌案）玉佩怎么会碎？
                管家：少爷，那道天雷本就是冲您来的！

                第2场 日 外 青石长街
                人物：沈砚、柳三娘
                柳三娘：（冷笑）你以为躲进书房就能避开宗门追杀？
                """;

        List<String> chunks = ScribeChunkingStrategy.chunk(WorkType.SHORT_DRAMA, script, 500, 80);
        assertEquals(2, chunks.size(), "短剧脚本应按 2 个场次原子切块");
        assertTrue(chunks.get(0).startsWith("第1场 夜 内 沈府书房"));
        assertTrue(chunks.get(0).contains("玉佩怎么会碎"));
        assertTrue(chunks.get(1).startsWith("第2场 日 外 青石长街"));
        assertTrue(chunks.get(1).contains("宗门追杀"));
    }

    @Test
    void shouldKeepSceneHeaderOnSubChunksForOversizedScene() {
        String header = "第3场 夜 外 悬崖绝壁";
        String longScene = header + "\n" + "沈砚与黑衣人在暴雨中交锋三十回合，剑气纵横。".repeat(80);

        List<String> chunks = ScribeChunkingStrategy.chunk(WorkType.SCRIPT, longScene, 300, 50);
        assertTrue(chunks.size() > 1, "超长单场应进一步切分为多块");
        for (String chunk : chunks) {
            assertTrue(chunk.startsWith(header), "每个子块都必须保留首行场头上下文");
        }
    }

    @Test
    void shouldRenderScriptSpecificContextHeadersForShortDrama() {
        ScribeWritingStyleMapper styleMapper = mock(ScribeWritingStyleMapper.class);
        ScribeChapterMemoryMapper chapterMemoryMapper = mock(ScribeChapterMemoryMapper.class);
        ScribeForeshadowingMapper foreshadowingMapper = mock(ScribeForeshadowingMapper.class);
        ScribeEntityStateMapper entityStateMapper = mock(ScribeEntityStateMapper.class);
        ScribeChapterMapper chapterMapper = mock(ScribeChapterMapper.class);
        ScribeLoreEntryMapper loreMapper = mock(ScribeLoreEntryMapper.class);
        ScribeLoreService loreService = mock(ScribeLoreService.class);
        ScribeMemoryRetriever retriever = mock(ScribeMemoryRetriever.class);
        ScribeWorkGuard workGuard = mock(ScribeWorkGuard.class);

        ScribeWork drama = new ScribeWork();
        drama.setId(2L);
        drama.setTitle("重生之我在青冥斩妖");
        drama.setWorkType(WorkType.SHORT_DRAMA.getCode());
        when(workGuard.requireOwnedWork(2L)).thenReturn(drama);

        ScribeWritingStyle style = new ScribeWritingStyle();
        style.setWorkId(2L);
        style.setPacingRule("前3秒强冲突，每集60秒结尾必留反转卡点");
        when(styleMapper.selectOne(any())).thenReturn(style);
        when(loreService.list(2L, null)).thenReturn(List.of());
        when(foreshadowingMapper.selectList(any())).thenReturn(List.of());
        when(entityStateMapper.selectList(any())).thenReturn(List.of());
        when(retriever.retrieverType()).thenReturn("hybrid_rag");
        when(retriever.recall(any(), any(), any(), anyInt())).thenReturn(List.of());

        ScribeChapter ep1 = new ScribeChapter();
        ep1.setId(10L);
        ep1.setWorkId(2L);
        ep1.setTitle("第1集 断剑觉醒");
        ep1.setSortOrder(100);
        ep1.setContent("第1场 夜 内 宗门大殿\n主角一剑斩断长老令牌。");
        when(chapterMapper.selectList(any())).thenReturn(List.of(ep1));

        ScribeChapterMemory mem = new ScribeChapterMemory();
        mem.setId(1L);
        mem.setWorkId(2L);
        mem.setChapterId(10L);
        mem.setSummary("主角当众亮出真身，反转打脸长老。");
        mem.setEndingHook("大殿之外传来掌门闭关破出的钟声");
        when(chapterMemoryMapper.selectList(any())).thenReturn(List.of(mem));

        ScribeMemoryServiceImpl service = new ScribeMemoryServiceImpl(
                styleMapper, chapterMemoryMapper, foreshadowingMapper, entityStateMapper,
                chapterMapper, loreMapper, loreService, retriever, workGuard);

        WritingContextPackVO pack = service.assembleWritingContext(2L, null, "掌门出关", List.of(), 4, null);
        assertEquals("short_drama", pack.getWorkType());
        assertTrue(pack.getRenderedPrompt().contains("剧本/短剧节奏与台词红线"));
        assertTrue(pack.getRenderedPrompt().contains("近期分集/分场剧情摘要"));
        assertTrue(pack.getRenderedPrompt().contains("集尾卡点："));
        assertTrue(pack.getRenderedPrompt().contains("上集/上一场结尾卡点衔接"));
    }
}
