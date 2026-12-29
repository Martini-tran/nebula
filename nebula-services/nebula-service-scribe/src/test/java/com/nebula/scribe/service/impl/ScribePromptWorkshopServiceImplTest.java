package com.nebula.scribe.service.impl;

import com.nebula.scribe.ai.ScribeAiGateway;
import com.nebula.scribe.dto.PromptDistillRequest;
import com.nebula.scribe.dto.PromptFeedbackRequest;
import com.nebula.scribe.dto.PromptOptimizeRequest;
import com.nebula.scribe.dto.PromptWorkshopSaveRequest;
import com.nebula.scribe.entity.ScribeAiPrompt;
import com.nebula.scribe.entity.ScribePromptFeedback;
import com.nebula.scribe.entity.ScribePromptMeta;
import com.nebula.scribe.entity.ScribePromptVersion;
import com.nebula.scribe.mapper.ScribeAiPromptMapper;
import com.nebula.scribe.mapper.ScribePromptFeedbackMapper;
import com.nebula.scribe.mapper.ScribePromptMetaMapper;
import com.nebula.scribe.mapper.ScribePromptVersionMapper;
import com.nebula.scribe.vo.PromptFeedbackVO;
import com.nebula.scribe.vo.PromptVersionVO;
import com.nebula.scribe.vo.PromptWorkshopItemVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 提示词工坊服务核心闭环单元测试
 * 1. 验证多维分类筛选、草稿保存不覆盖线上生效版、版本激活回滚及自动留存 v1 基线快照
 * 2. 验证精修缺陷反馈自动归类标签（如多手指 -> {@code hands_anatomy}）、AI 诊断生成 {@code vNext} 草稿及好词提炼成参数化模板
 *
 * @date: 2026-12-27 23:42:00
 * @author xiangqian
 */
class ScribePromptWorkshopServiceImplTest {

    private ScribeAiPromptMapper promptMapper;
    private ScribePromptMetaMapper metaMapper;
    private ScribePromptVersionMapper versionMapper;
    private ScribePromptFeedbackMapper feedbackMapper;
    private ScribeAiGateway aiGateway;
    private ScribePromptWorkshopServiceImpl service;

    private final List<ScribeAiPrompt> promptStore = new ArrayList<>();
    private final List<ScribePromptMeta> metaStore = new ArrayList<>();
    private final List<ScribePromptVersion> versionStore = new ArrayList<>();
    private final List<ScribePromptFeedback> feedbackStore = new ArrayList<>();
    private final AtomicLong idSeq = new AtomicLong(100L);

    /**
     * 初始化内存态 Mock 存储与提示词工坊服务
     */
    @BeforeEach
    void setUp() {
        promptMapper = mock(ScribeAiPromptMapper.class);
        metaMapper = mock(ScribePromptMetaMapper.class);
        versionMapper = mock(ScribePromptVersionMapper.class);
        feedbackMapper = mock(ScribePromptFeedbackMapper.class);
        aiGateway = mock(ScribeAiGateway.class);

        when(promptMapper.selectList(any())).thenAnswer(inv -> new ArrayList<>(promptStore));
        when(promptMapper.selectOne(any())).thenAnswer(inv -> promptStore.isEmpty() ? null : promptStore.getLast());
        when(promptMapper.insert(any(ScribeAiPrompt.class))).thenAnswer(inv -> {
            ScribeAiPrompt e = inv.getArgument(0);
            e.setId(idSeq.incrementAndGet());
            promptStore.add(e);
            return 1;
        });
        when(promptMapper.updateById(any(ScribeAiPrompt.class))).thenReturn(1);

        when(metaMapper.selectList(any())).thenAnswer(inv -> new ArrayList<>(metaStore));
        when(metaMapper.selectOne(any())).thenAnswer(inv -> metaStore.isEmpty() ? null : metaStore.getLast());
        when(metaMapper.insert(any(ScribePromptMeta.class))).thenAnswer(inv -> {
            ScribePromptMeta m = inv.getArgument(0);
            m.setId(idSeq.incrementAndGet());
            metaStore.add(m);
            return 1;
        });
        when(metaMapper.updateById(any(ScribePromptMeta.class))).thenReturn(1);

        when(versionMapper.selectCount(any())).thenAnswer(inv -> (long) versionStore.size());
        when(versionMapper.selectList(any())).thenAnswer(inv -> versionStore.stream()
                .sorted(Comparator.comparingInt(ScribePromptVersion::getVersionNo).reversed())
                .toList());
        when(versionMapper.selectOne(any())).thenAnswer(inv -> versionStore.stream()
                .max(Comparator.comparingInt(ScribePromptVersion::getVersionNo))
                .orElse(null));
        when(versionMapper.insert(any(ScribePromptVersion.class))).thenAnswer(inv -> {
            ScribePromptVersion v = inv.getArgument(0);
            v.setId(idSeq.incrementAndGet());
            versionStore.add(v);
            return 1;
        });
        when(versionMapper.update(any(), any())).thenReturn(1);

        when(feedbackMapper.selectList(any())).thenAnswer(inv -> new ArrayList<>(feedbackStore));
        when(feedbackMapper.insert(any(ScribePromptFeedback.class))).thenAnswer(inv -> {
            ScribePromptFeedback f = inv.getArgument(0);
            f.setId(idSeq.incrementAndGet());
            feedbackStore.add(f);
            return 1;
        });

        ScribePromptServiceImpl baseService = new ScribePromptServiceImpl(promptMapper);
        service = new ScribePromptWorkshopServiceImpl(
                baseService, metaMapper, versionMapper, feedbackMapper, aiGateway);
    }

    /**
     * 验证多维分类筛选能准确按阶段与模型家族过滤内置与数据库模板
     */
    @Test
    @SuppressWarnings("unchecked")
    void listWorkshopFiltersByStageAndModelFamily() {
        Map<String, Object> all = service.listWorkshop(null, null, null, null, null);
        List<PromptWorkshopItemVO> allItems = (List<PromptWorkshopItemVO>) all.get("items");
        assertTrue(allItems.size() >= 12);

        Map<String, Object> castingOnly = service.listWorkshop("casting", null, "gemini_image", null, null);
        List<PromptWorkshopItemVO> castingItems = (List<PromptWorkshopItemVO>) castingOnly.get("items");
        assertEquals(3, castingItems.size());
        assertTrue(castingItems.stream().allMatch(i -> "casting".equals(i.getStage())));

        Map<String, Object> videoOnly = service.listWorkshop("video", null, null, null, null);
        List<PromptWorkshopItemVO> videoItems = (List<PromptWorkshopItemVO>) videoOnly.get("items");
        assertEquals(8, videoItems.size());
        assertTrue(videoItems.stream().allMatch(i -> "video".equals(i.getStage())));
        assertEquals(5, videoItems.stream().filter(i -> i.getPromptCode().startsWith("scribe.video.policy.")).count());
    }

    /**
     * 验证保存草稿时先留存 v1 基线并生成 v2 draft，不覆盖线上生效正文
     */
    @Test
    void saveAsDraftPreservesBaselineAndCreatesDraftVersion() {
        PromptWorkshopSaveRequest req = new PromptWorkshopSaveRequest();
        req.setPromptCode("scribe.image.storyboard.keyframe");
        req.setName("分镜首帧实验版");
        req.setContent("实验版正文 {{aspect_ratio}} {{visual_action}}");
        req.setStage("storyboard");
        req.setStyle("cyber_noir");
        req.setModelFamily("gemini_image");
        req.setTags(List.of("雨夜悬疑", "电影感"));
        req.setSaveAsDraft(true);
        req.setChangeLog("尝试赛博悬疑布光版本");

        PromptWorkshopItemVO vo = service.save(req);
        assertEquals(2, versionStore.size());
        assertEquals("active", versionStore.get(0).getStatus());
        assertEquals(1, versionStore.get(0).getVersionNo());
        assertEquals("draft", versionStore.get(1).getStatus());
        assertEquals(2, versionStore.get(1).getVersionNo());
        assertEquals(2, vo.getLatestDraftVersion());
        // 线上 ai_prompt 未被草稿覆盖
        assertTrue(promptStore.isEmpty());
    }

    /**
     * 验证反馈自动推断缺陷标签，且 AI 优化（含大模型返回与离线降级）产出 draft 候选版本
     */
    @Test
    void recordFeedbackInfersIssueTagAndAiOptimizeCreatesDraft() {
        PromptFeedbackRequest fbReq = new PromptFeedbackRequest();
        fbReq.setFeedbackType("refine_issue");
        fbReq.setFeedbackText("人物左手多了一根手指，光线略微偏暗");
        PromptFeedbackVO fb = service.recordFeedback("scribe.image.casting.character", fbReq);
        assertEquals("hands_anatomy", fb.getIssueTag());
        assertEquals(1, metaStore.getLast().getRefineCount());

        // 模拟大模型在线返回 JSON 优化稿
        when(aiGateway.isAvailable()).thenReturn(true);
        when(aiGateway.complete(anyString(), anyString(), anyDouble(), any())).thenReturn(
                new ScribeAiGateway.AiCompletion(
                        """
                        ```json
                        {
                          "improvedContent": "画幅 {{aspect_ratio}}，严格五指自然结构，角色 {{character_name}} 定妆图",
                          "improvedNegativePrompt": "多手指, 畸形手掌, 欠曝",
                          "changeLog": "针对多手指反馈强化手部解剖约束与负向词",
                          "suggestedTags": ["手部加固", "高稳定性"]
                        }
                        ```
                        """,
                        320,
                        "mock-model"));

        PromptOptimizeRequest optReq = new PromptOptimizeRequest();
        optReq.setGoal("修复多手指畸变");
        PromptVersionVO draft = service.optimizeWithAi("scribe.image.casting.character", optReq);
        assertEquals("draft", draft.getStatus());
        assertEquals("ai_optimize", draft.getOrigin());
        assertTrue(draft.getContent().contains("严格五指自然结构"));
        assertTrue(draft.getNegativePrompt().contains("多手指"));
    }

    /**
     * 验证好词一键提炼（离线降级路径）自动生成参数化模板并提取占位符变量
     */
    @Test
    void distillPromptCreatesParameterizedTemplateWithFallback() {
        when(aiGateway.isAvailable()).thenReturn(false);
        PromptDistillRequest req = new PromptDistillRequest();
        req.setRawPrompt("古风青石雨夜，电影胶片颗粒感，冷暖侧逆光轮廓光，浅景深人物特写");
        req.setInstruction("强调自然五指结构与眼神高光");
        req.setTargetPromptCode("scribe.custom.rainy_closeup");
        req.setTargetName("雨夜电影感特写模板");
        req.setSaveAsDraft(false);

        Map<String, Object> result = service.distillPrompt(req);
        assertEquals("scribe.custom.rainy_closeup", result.get("promptCode"));
        assertEquals("cinematic_ancient", result.get("style"));
        assertNotNull(result.get("content"));
        assertTrue(String.valueOf(result.get("content")).contains("{{aspect_ratio}}"));
    }
}
