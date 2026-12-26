package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.ai.ScribeAiGateway;
import com.nebula.scribe.dto.AiGenerateRequest;
import com.nebula.scribe.dto.ChapterMemorySaveRequest;
import com.nebula.scribe.dto.EntityStateSaveRequest;
import com.nebula.scribe.dto.ForeshadowingSaveRequest;
import com.nebula.scribe.entity.ScribeWork;
import com.nebula.scribe.mapper.ScribeWorkMapper;
import com.nebula.scribe.memory.ScribeMemoryRetriever;
import com.nebula.scribe.service.ScribeChapterService;
import com.nebula.scribe.service.ScribeLoreService;
import com.nebula.scribe.service.ScribeMemoryService;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.vo.AiGenerateResultVO;
import com.nebula.scribe.vo.ChapterDetailVO;
import com.nebula.scribe.vo.ChapterMemoryExtractResultVO;
import com.nebula.scribe.vo.ChapterMemoryVO;
import com.nebula.scribe.vo.EntityStateVO;
import com.nebula.scribe.vo.ForeshadowingVO;
import com.nebula.scribe.vo.LoreEntryVO;
import com.nebula.scribe.vo.WritingContextPackVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 站内 AI 写作辅助与章节记忆提炼服务单元测试
 * 1. 验证 AI 写作动作自动注入 4 层记忆包、找灵感选项解析与非法动作拦截
 * 2. 验证章节一键提炼记忆在大模型 JSON 模式与离线本地启发式降级模式下的落库行为
 *
 * @date: 2026-12-26 18:24:00
 * @author xiangqian
 */
class ScribeAiServiceImplTest {

    private ScribeAiGateway aiGateway;
    private ScribeMemoryService memoryService;
    private ScribeMemoryRetriever memoryRetriever;
    private ScribeChapterService chapterService;
    private ScribeLoreService loreService;
    private ScribeWorkMapper workMapper;
    private ScribeAiServiceImpl service;

    /**
     * 初始化 MyBatis-Plus 作品实体元数据
     */
    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ScribeWork.class);
    }

    /**
     * 每个用例前装配登录作者与桩服务
     */
    @BeforeEach
    void setUp() {
        aiGateway = mock(ScribeAiGateway.class);
        memoryService = mock(ScribeMemoryService.class);
        memoryRetriever = mock(ScribeMemoryRetriever.class);
        chapterService = mock(ScribeChapterService.class);
        loreService = mock(ScribeLoreService.class);
        workMapper = mock(ScribeWorkMapper.class);

        when(memoryRetriever.retrieverType()).thenReturn("keyword");
        service = new ScribeAiServiceImpl(
                aiGateway, memoryService, memoryRetriever, chapterService, loreService, new ScribeWorkGuard(workMapper));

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
     * 验证 AI 续写与找灵感自动将 4 层记忆渲染进系统提示词，并正确解析候选列表
     */
    @Test
    void generateInjectsMemoryContextAndParsesOptions() {
        WritingContextPackVO pack = new WritingContextPackVO();
        pack.setRenderedPrompt("## [L0] 文风规则\n冷峻白描\n## [L2] 伏笔\n断刀刻痕");
        pack.setEstimatedTokens(120);
        when(memoryService.assembleWritingContext(eq(7L), eq(101L), any(), any(), eq(6))).thenReturn(pack);
        when(aiGateway.complete(anyString(), anyString(), anyDouble(), any()))
                .thenReturn(new ScribeAiGateway.AiCompletion("1. 柳三娘反客为主提出交易\n2. 更夫在门外撞破秘密", 280, "gpt-4o"));

        AiGenerateRequest req = new AiGenerateRequest();
        req.setAction("brainstorm");
        req.setWorkId(7L);
        req.setChapterId(101L);
        req.setInstruction("设计一个反转");

        AiGenerateResultVO res = service.generate(req);

        ArgumentCaptor<String> sysCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiGateway).complete(sysCaptor.capture(), anyString(), eq(0.9), any());
        assertTrue(sysCaptor.getValue().contains("断刀刻痕"));
        assertEquals(2, res.getOptions().size());
        assertEquals("柳三娘反客为主提出交易", res.getOptions().getFirst());
        assertEquals(280, res.getTokensUsed());
    }

    /**
     * 验证非法 AI 动作被 400 拦截
     */
    @Test
    void generateRejectsInvalidAction() {
        AiGenerateRequest req = new AiGenerateRequest();
        req.setAction("delete_everything");
        req.setWorkId(7L);

        BizException ex = assertThrows(BizException.class, () -> service.generate(req));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getCode());
    }

    /**
     * 验证大模型可用时一键提炼章节记忆并自动落库 L1 记忆卡、L2 伏笔与角色状态快照
     */
    @Test
    void extractChapterMemoryWithAiUpdatesL1AndL2() {
        ChapterDetailVO ch = new ChapterDetailVO();
        ch.setId(101L);
        ch.setTitle("第1章 雨夜来客");
        ch.setContent("沈砚在旧当铺拦截刺客，左肩受伤，缴获半枚镇妖令。");
        ch.setRevision(2L);
        when(chapterService.detail(7L, 101L)).thenReturn(ch);

        LoreEntryVO shen = new LoreEntryVO();
        shen.setId(1L);
        shen.setName("沈砚");
        when(loreService.list(7L, null)).thenReturn(List.of(shen));
        when(aiGateway.isAvailable()).thenReturn(true);
        when(aiGateway.complete(anyString(), anyString(), anyDouble(), any()))
                .thenReturn(new ScribeAiGateway.AiCompletion("""
                        ```json
                        {
                          "summary": "沈砚在旧当铺击退刺客并获得半枚镇妖令。",
                          "keyEvents": ["当铺夜袭", "缴获镇妖令"],
                          "featuredLoreNames": ["沈砚"],
                          "endingHook": "茶杯沿留有口脂痕",
                          "newForeshadowings": [
                            {"title": "镇妖令另一半去向", "detail": "半枚令牌断口尚新", "priority": "high", "payoffHint": "第10章揭晓"}
                          ],
                          "entityStates": [
                            {"loreName": "沈砚", "currentLocation": "旧当铺", "statusSummary": "左肩划伤", "possessions": ["半枚镇妖令"]}
                          ]
                        }
                        ```
                        """, 410, "gpt-4o"));

        ChapterMemoryVO savedMem = new ChapterMemoryVO();
        savedMem.setChapterId(101L);
        savedMem.setSummary("沈砚在旧当铺击退刺客并获得半枚镇妖令。");
        when(memoryService.saveChapterMemory(eq(7L), eq(101L), any(ChapterMemorySaveRequest.class))).thenReturn(savedMem);
        when(memoryService.createForeshadowing(eq(7L), any(ForeshadowingSaveRequest.class))).thenReturn(new ForeshadowingVO());
        when(memoryService.saveEntityState(eq(7L), eq(1L), any(EntityStateSaveRequest.class))).thenReturn(new EntityStateVO());

        ChapterMemoryExtractResultVO res = service.extractChapterMemory(7L, 101L, true);

        assertEquals("ai", res.getMode());
        assertEquals(1, res.getExtractedForeshadowings().size());
        assertEquals(1, res.getUpdatedEntityStates().size());
        assertEquals(410, res.getTokensUsed());
    }

    /**
     * 验证未配置大模型时自动降级本地启发式提炼，自动识别出场设定并落库 L1 记忆卡
     */
    @Test
    void extractChapterMemoryFallsBackToHeuristicWhenAiUnavailable() {
        ChapterDetailVO ch = new ChapterDetailVO();
        ch.setId(101L);
        ch.setTitle("第1章 雨夜来客");
        ch.setContent("沈砚推开旧当铺木门。\n\n窗台上赫然留着半只朝外的湿脚印。");
        ch.setRevision(1L);
        when(chapterService.detail(7L, 101L)).thenReturn(ch);

        LoreEntryVO shen = new LoreEntryVO();
        shen.setId(1L);
        shen.setName("沈砚");
        when(loreService.list(7L, null)).thenReturn(List.of(shen));
        when(aiGateway.isAvailable()).thenReturn(false);

        ChapterMemoryVO savedMem = new ChapterMemoryVO();
        savedMem.setChapterId(101L);
        when(memoryService.saveChapterMemory(eq(7L), eq(101L), any(ChapterMemorySaveRequest.class))).thenReturn(savedMem);

        ChapterMemoryExtractResultVO res = service.extractChapterMemory(7L, 101L, true);

        assertEquals("heuristic", res.getMode());
        assertEquals(0, res.getTokensUsed());
        ArgumentCaptor<ChapterMemorySaveRequest> captor = ArgumentCaptor.forClass(ChapterMemorySaveRequest.class);
        verify(memoryService).saveChapterMemory(eq(7L), eq(101L), captor.capture());
        assertEquals(List.of(1L), captor.getValue().getFeaturedLoreIds());
        assertNotNull(captor.getValue().getEndingHook());
    }
}
