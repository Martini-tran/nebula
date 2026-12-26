package com.nebula.scribe.service.impl;

import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.ai.ScribeAiGateway;
import com.nebula.scribe.dto.AiGenerateRequest;
import com.nebula.scribe.dto.ChapterMemorySaveRequest;
import com.nebula.scribe.dto.EntityStateSaveRequest;
import com.nebula.scribe.dto.ForeshadowingSaveRequest;
import com.nebula.scribe.memory.ScribeMemoryRetriever;
import com.nebula.scribe.service.ScribeAiService;
import com.nebula.scribe.service.ScribeChapterService;
import com.nebula.scribe.service.ScribeLoreService;
import com.nebula.scribe.service.ScribeMemoryService;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.vo.AiGenerateResultVO;
import com.nebula.scribe.vo.ChapterDetailVO;
import com.nebula.scribe.vo.ChapterListVO;
import com.nebula.scribe.vo.ChapterMemoryExtractResultVO;
import com.nebula.scribe.vo.ChapterMemoryVO;
import com.nebula.scribe.vo.EntityStateVO;
import com.nebula.scribe.vo.ForeshadowingVO;
import com.nebula.scribe.vo.LoreEntryVO;
import com.nebula.scribe.vo.WritingContextPackVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 站内 AI 写作辅助与章节记忆自动提炼服务实现
 * 1. 所有写作辅助动作均通过 {@link ScribeMemoryService} 自动注入 L0+L1+L2+L3 记忆包，确保续写不吃书、不 OOC
 * 2. 章节记忆提炼优先调用大模型输出结构化 JSON 并落库 L1/L2；未配置模型时自动降级本地启发式提炼，保证离线可用
 *
 * @date: 2026-12-26 18:22:00
 * @author xiangqian
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScribeAiServiceImpl implements ScribeAiService {

    /**
     * 受支持的 AI 辅助动作集合
     */
    private static final Set<String> VALID_ACTIONS = Set.of(
            "continue", "polish", "expand", "condense", "rewrite", "brainstorm", "outline", "critique");

    /**
     * 需要返回候选列表的动作集合
     */
    private static final Set<String> OPTION_ACTIONS = Set.of("brainstorm", "outline");

    /**
     * 风格预设中文说明映射
     */
    private static final Map<String, String> STYLE_HINTS = Map.of(
            "auto", "自动贴合作品既有文风与语感",
            "plain", "简洁白描，短句为主，克制修饰",
            "lyric", "细腻抒情，侧重感官与心理描写",
            "tense", "紧张快节奏，高密度冲突推进",
            "classical", "古典雅致，偏东方意象与凝练用词");

    /**
     * 本地启发式摘要最大长度
     */
    private static final int HEURISTIC_SUMMARY_MAX = 260;

    /**
     * 独立 JSON 解析器（解析模型返回的结构化提炼 JSON）
     */
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * 写作台大模型调用网关
     */
    private final ScribeAiGateway aiGateway;

    /**
     * 4 层记忆业务服务
     */
    private final ScribeMemoryService memoryService;

    /**
     * L3 记忆检索引擎（用于状态查询）
     */
    private final ScribeMemoryRetriever memoryRetriever;

    /**
     * 章节业务服务
     */
    private final ScribeChapterService chapterService;

    /**
     * 设定库业务服务
     */
    private final ScribeLoreService loreService;

    /**
     * 作品归属守卫
     */
    private final ScribeWorkGuard workGuard;

    /**
     * 查询站内 AI 模型与 L3 检索引擎就绪状态
     *
     * @return 状态映射
     */
    @Override
    public Map<String, Object> status() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("available", aiGateway.isAvailable());
        info.put("retrieverType", memoryRetriever.retrieverType());
        info.put("fallbackMemoryExtraction", true);
        return info;
    }

    /**
     * 执行站内 AI 写作辅助生成（自动融合 4 层作品记忆）
     *
     * @param req 生成请求体
     * @return 生成结果视图
     */
    @Override
    public AiGenerateResultVO generate(AiGenerateRequest req) {
        if (req == null || !StringUtils.hasText(req.getAction()) || req.getWorkId() == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "AI 动作与作品ID不能为空");
        }
        String action = req.getAction().trim();
        if (!VALID_ACTIONS.contains(action)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "不支持的 AI 写作动作: " + action);
        }

        workGuard.requireOwnedWork(req.getWorkId());

        String sceneHint = buildSceneHint(req);
        WritingContextPackVO memoryPack = memoryService.assembleWritingContext(
                req.getWorkId(), req.getChapterId(), sceneHint, req.getLoreIds(), 6);

        String systemPrompt = buildWritingSystemPrompt(memoryPack, req.getStyle());
        String userPrompt = buildActionUserPrompt(action, req);
        double temperature = resolveTemperature(action);

        ScribeAiGateway.AiCompletion completion = aiGateway.complete(systemPrompt, userPrompt, temperature, null);
        List<String> options = OPTION_ACTIONS.contains(action) ? parseListOptions(completion.content()) : null;

        AiGenerateResultVO result = new AiGenerateResultVO();
        result.setId("ai-" + UUID.randomUUID().toString().substring(0, 12));
        result.setAction(action);
        result.setContent(completion.content());
        result.setOptions(options != null && !options.isEmpty() ? options : null);
        result.setTokensUsed(completion.tokensUsed());
        result.setCreateTime(LocalDateTime.now());

        log.info("站内 AI 写作辅助完成, workId={}, action={}, estMemoryTokens={}, usedTokens={}",
                req.getWorkId(), action, memoryPack.getEstimatedTokens(), completion.tokensUsed());
        return result;
    }

    /**
     * 全书一致性与防吃书体检
     *
     * @param workId 作品ID
     * @return 体检报告视图
     */
    @Override
    public AiGenerateResultVO checkConsistency(Long workId) {
        workGuard.requireOwnedWork(workId);
        WritingContextPackVO memoryPack = memoryService.assembleWritingContext(workId, null, null, null, 8);
        List<ChapterListVO> chapters = chapterService.list(workId);

        // 抓取最近最多 3 章正文的浓缩片段供模型与 L2 状态快照、未回收伏笔交叉比对
        StringBuilder recentExcerpts = new StringBuilder();
        int fromIdx = Math.max(0, chapters.size() - 3);
        for (int i = fromIdx; i < chapters.size(); i++) {
            ChapterDetailVO detail = chapterService.detail(workId, chapters.get(i).getId());
            recentExcerpts.append("### ").append(detail.getTitle()).append('\n');
            String body = detail.getContent() != null ? detail.getContent().trim() : "";
            recentExcerpts.append(body.length() > 2500 ? body.substring(0, 2500) + "……" : body).append("\n\n");
        }

        String systemPrompt = """
                你是资深长篇小说与短剧主编审，专职负责「防吃书与全书一致性体检」。
                请严格对照下方 4 层作品记忆（L0 硬规则、L1 历史摘要、L2 角色状态快照与待回收伏笔），审阅近期章节正文。
                输出要求：
                1. 分条列出发现的逻辑漏洞、角色状态/物品持有矛盾、信息越权（角色说出了尚未得知的情报）、时间线冲突或高优伏笔遗忘风险；
                2. 每条给出具体的章节位置与可执行修改建议；
                3. 若未发现明显冲突，请明确给出「暂未发现硬性矛盾」并给 2 条节奏提升建议。
                """;
        String userPrompt = memoryPack.getRenderedPrompt() + "\n\n## 近期章节原文抽检\n" + recentExcerpts;

        ScribeAiGateway.AiCompletion completion = aiGateway.complete(systemPrompt, userPrompt, 0.3, null);
        AiGenerateResultVO result = new AiGenerateResultVO();
        result.setId("check-" + UUID.randomUUID().toString().substring(0, 12));
        result.setAction("critique");
        result.setContent(completion.content());
        result.setOptions(null);
        result.setTokensUsed(completion.tokensUsed());
        result.setCreateTime(LocalDateTime.now());

        log.info("全书一致性体检完成, workId={}, checkedChapters={}, usedTokens={}",
                workId, chapters.size() - fromIdx, completion.tokensUsed());
        return result;
    }

    /**
     * 从章节正文一键提炼 L1 单章记忆卡及 L2 伏笔/角色状态（未启用模型时自动降级本地启发式提炼）
     *
     * @param workId        作品ID
     * @param chapterId     章节ID
     * @param applyToLedger 是否同步更新 L2 伏笔与角色状态快照
     * @return 提炼与落库结果视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChapterMemoryExtractResultVO extractChapterMemory(Long workId, Long chapterId, boolean applyToLedger) {
        workGuard.requireOwnedWork(workId);
        ChapterDetailVO chapter = chapterService.detail(workId, chapterId);
        String content = chapter.getContent() != null ? chapter.getContent().trim() : "";
        if (!StringUtils.hasText(content)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "当前章节正文为空，无法提炼记忆卡");
        }

        List<LoreEntryVO> allLore = loreService.list(workId, null);
        if (!aiGateway.isAvailable()) {
            return extractHeuristically(workId, chapter, content, allLore);
        }

        Map<String, LoreEntryVO> loreByName = new HashMap<>(allLore.size());
        List<String> loreNames = new ArrayList<>(allLore.size());
        for (LoreEntryVO lore : allLore) {
            loreByName.put(lore.getName().trim(), lore);
            loreNames.add(lore.getName().trim());
        }

        String systemPrompt = """
                你是专业长篇小说记忆整理助手。请阅读给定章节正文与已有设定名称列表，仅输出一个合法 JSON 对象（不要输出多余解释或 Markdown 文本），结构如下：
                {
                  "summary": "150~300字本章核心剧情摘要",
                  "keyEvents": ["关键转折1", "关键转折2"],
                  "featuredLoreNames": ["本章出场的已有设定名"],
                  "endingHook": "章尾状态或悬念钩子（一句话）",
                  "newForeshadowings": [
                    {"title": "伏笔短标题", "detail": "埋设细节", "priority": "high|medium|low", "payoffHint": "可能回收方向"}
                  ],
                  "entityStates": [
                    {"loreName": "已有设定名", "currentLocation": "最新位置", "statusSummary": "截至本章最新状态", "possessions": ["持有物"], "secretKnowledge": "已知/未知秘密"}
                  ]
                }
                """;
        String userPrompt = "章节标题：" + chapter.getTitle()
                + "\n已有设定名称：" + String.join("、", loreNames)
                + "\n\n章节正文：\n" + (content.length() > 12000 ? content.substring(0, 12000) : content);

        ScribeAiGateway.AiCompletion completion = aiGateway.complete(systemPrompt, userPrompt, 0.2, null);
        JsonNode root = parseJsonLenient(completion.content());
        if (root == null || !StringUtils.hasText(root.path("summary").asString(""))) {
            log.warn("AI 记忆提炼返回非预期 JSON，降级本地启发式提炼, workId={}, chapterId={}", workId, chapterId);
            return extractHeuristically(workId, chapter, content, allLore);
        }

        List<String> keyEvents = readStringArray(root.path("keyEvents"));
        List<Long> featuredIds = new ArrayList<>();
        for (String name : readStringArray(root.path("featuredLoreNames"))) {
            LoreEntryVO matched = loreByName.get(name.trim());
            if (matched != null) {
                featuredIds.add(matched.getId());
            }
        }

        ChapterMemorySaveRequest memReq = new ChapterMemorySaveRequest();
        memReq.setSummary(root.path("summary").asString("").trim());
        memReq.setKeyEvents(keyEvents);
        memReq.setFeaturedLoreIds(featuredIds);
        memReq.setEndingHook(trimToNull(root.path("endingHook").asString("")));
        memReq.setSourceRevision(chapter.getRevision());
        ChapterMemoryVO savedMem = memoryService.saveChapterMemory(workId, chapterId, memReq);

        List<ForeshadowingVO> createdFs = new ArrayList<>();
        List<EntityStateVO> updatedStates = new ArrayList<>();
        if (applyToLedger) {
            JsonNode fsNode = root.path("newForeshadowings");
            if (fsNode.isArray()) {
                for (JsonNode item : fsNode) {
                    String title = item.path("title").asString("").trim();
                    String detail = item.path("detail").asString("").trim();
                    if (!StringUtils.hasText(title) || !StringUtils.hasText(detail)) {
                        continue;
                    }
                    ForeshadowingSaveRequest fsReq = new ForeshadowingSaveRequest();
                    fsReq.setTitle(title);
                    fsReq.setDetail(detail);
                    fsReq.setStatus("open");
                    String prio = item.path("priority").asString("medium").trim();
                    fsReq.setPriority(Set.of("high", "medium", "low").contains(prio) ? prio : "medium");
                    fsReq.setPlantedChapterId(chapterId);
                    fsReq.setPayoffHint(trimToNull(item.path("payoffHint").asString("")));
                    fsReq.setRelatedLoreIds(featuredIds);
                    createdFs.add(memoryService.createForeshadowing(workId, fsReq));
                }
            }

            JsonNode statesNode = root.path("entityStates");
            if (statesNode.isArray()) {
                for (JsonNode item : statesNode) {
                    String loreName = item.path("loreName").asString("").trim();
                    String summary = item.path("statusSummary").asString("").trim();
                    LoreEntryVO lore = loreByName.get(loreName);
                    if (lore == null || !StringUtils.hasText(summary)) {
                        continue;
                    }
                    EntityStateSaveRequest stReq = new EntityStateSaveRequest();
                    stReq.setAsOfChapterId(chapterId);
                    stReq.setCurrentLocation(trimToNull(item.path("currentLocation").asString("")));
                    stReq.setStatusSummary(summary);
                    stReq.setPossessions(readStringArray(item.path("possessions")));
                    stReq.setSecretKnowledge(trimToNull(item.path("secretKnowledge").asString("")));
                    updatedStates.add(memoryService.saveEntityState(workId, lore.getId(), stReq));
                }
            }
        }

        log.info("章节 AI 记忆提炼完成, workId={}, chapterId={}, newFs={}, updatedStates={}, tokens={}",
                workId, chapterId, createdFs.size(), updatedStates.size(), completion.tokensUsed());

        ChapterMemoryExtractResultVO result = new ChapterMemoryExtractResultVO();
        result.setMode("ai");
        result.setChapterMemory(savedMem);
        result.setExtractedForeshadowings(createdFs);
        result.setUpdatedEntityStates(updatedStates);
        result.setTokensUsed(completion.tokensUsed());
        return result;
    }

    /**
     * 未启用外部模型时的本地启发式记忆卡提炼：自动识别出场设定、截取首尾关键段落并落库 L1
     *
     * @param workId  作品ID
     * @param chapter 章节详情
     * @param content 章节纯文本正文
     * @param allLore 作品全部设定列表
     * @return 本地提炼结果视图
     */
    private ChapterMemoryExtractResultVO extractHeuristically(Long workId,
                                                              ChapterDetailVO chapter,
                                                              String content,
                                                              List<LoreEntryVO> allLore) {
        String[] paragraphs = content.split("\\n+");
        List<String> cleanParas = new ArrayList<>();
        for (String p : paragraphs) {
            String t = p.trim();
            if (!t.isEmpty()) {
                cleanParas.add(t);
            }
        }

        String summary = StringUtils.hasText(chapter.getSynopsis())
                ? chapter.getSynopsis().trim()
                : buildHeuristicSummary(cleanParas);
        String endingHook = cleanParas.isEmpty() ? null : truncate(cleanParas.getLast(), 160);

        List<Long> mentionedLoreIds = new ArrayList<>();
        for (LoreEntryVO lore : allLore) {
            if (StringUtils.hasText(lore.getName()) && content.contains(lore.getName())) {
                mentionedLoreIds.add(lore.getId());
            }
        }

        List<String> keyEvents = new ArrayList<>();
        if (!cleanParas.isEmpty()) {
            keyEvents.add(truncate(cleanParas.getFirst(), 80));
            if (cleanParas.size() >= 3) {
                keyEvents.add(truncate(cleanParas.get(cleanParas.size() / 2), 80));
            }
        }

        ChapterMemorySaveRequest req = new ChapterMemorySaveRequest();
        req.setSummary(summary);
        req.setKeyEvents(keyEvents);
        req.setFeaturedLoreIds(mentionedLoreIds);
        req.setEndingHook(endingHook);
        req.setSourceRevision(chapter.getRevision());
        ChapterMemoryVO saved = memoryService.saveChapterMemory(workId, chapter.getId(), req);

        log.info("章节本地启发式记忆提炼完成, workId={}, chapterId={}, matchedLore={}",
                workId, chapter.getId(), mentionedLoreIds.size());

        ChapterMemoryExtractResultVO result = new ChapterMemoryExtractResultVO();
        result.setMode("heuristic");
        result.setChapterMemory(saved);
        result.setExtractedForeshadowings(List.of());
        result.setUpdatedEntityStates(List.of());
        result.setTokensUsed(0);
        return result;
    }

    /**
     * 构造注入 4 层记忆的写作系统提示词
     *
     * @param memoryPack 4 层写作上下文包
     * @param styleCode  前端风格预设编码
     * @return 系统提示词
     */
    private String buildWritingSystemPrompt(WritingContextPackVO memoryPack, String styleCode) {
        String styleHint = STYLE_HINTS.getOrDefault(styleCode != null ? styleCode : "auto", STYLE_HINTS.get("auto"));
        return """
                你是资深中文长篇小说与短剧编剧助手。请严格遵循下方 4 层作品记忆，不得违背 L0 文风红线，不得与 L2 角色最新状态或物品持有情况矛盾。
                文风倾向：%s
                直接输出可采纳的创作结果，不要添加寒暄或额外解释。

                %s
                """.formatted(styleHint, memoryPack.getRenderedPrompt());
    }

    /**
     * 根据动作类型构造用户提示词
     *
     * @param action 动作编码
     * @param req    请求参数
     * @return 用户提示词
     */
    private String buildActionUserPrompt(String action, AiGenerateRequest req) {
        StringBuilder sb = new StringBuilder();
        switch (action) {
            case "continue" -> sb.append("【任务：续写正文】请紧承下文语气与情节继续往下写。\n");
            case "polish" -> sb.append("【任务：润色选中段落】保持原意与事件不变，优化措辞、节奏与画面感。\n");
            case "expand" -> sb.append("【任务：扩写选中段落】补充动作、环境声景、神态与心理细节，把段落写厚。\n");
            case "condense" -> sb.append("【任务：缩写精简】删去冗余铺陈，保留核心信息与情绪张力。\n");
            case "rewrite" -> sb.append("【任务：改写段落】按要求换一种表达方式或叙事切入点重写。\n");
            case "brainstorm" -> sb.append("【任务：剧情找灵感】请给出 4 个差异明显、有戏剧张力的后续走向，每条以「1. 」「2. 」编号单行输出。\n");
            case "outline" -> sb.append("【任务：拆章节大纲】请拆成 4~6 个可执行章节或场次要点，每条以「1. 」「2. 」编号单行输出。\n");
            case "critique" -> sb.append("【任务：挑毛病与审稿】请从逻辑漏洞、人物 OOC、节奏松紧与伏笔照应 4 个角度指出具体问题与修改建议。\n");
            default -> sb.append("【任务】请根据下文协助创作。\n");
        }
        if (req.getTargetWords() != null) {
            sb.append("期望字数：约 ").append(req.getTargetWords()).append(" 字。\n");
        }
        if (StringUtils.hasText(req.getInstruction())) {
            sb.append("作者附加要求：").append(req.getInstruction().trim()).append('\n');
        }
        if (StringUtils.hasText(req.getPrecedingText())) {
            sb.append("\n【光标前上文】\n").append(req.getPrecedingText().trim()).append('\n');
        }
        if (StringUtils.hasText(req.getSelection())) {
            sb.append("\n【选中正文片段】\n").append(req.getSelection().trim()).append('\n');
        }
        return sb.toString();
    }

    /**
     * 拼装用于驱动 L3 检索的场景提示词
     *
     * @param req 生成请求体
     * @return 场景检索词
     */
    private static String buildSceneHint(AiGenerateRequest req) {
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(req.getInstruction())) {
            sb.append(req.getInstruction().trim()).append(' ');
        }
        if (StringUtils.hasText(req.getSelection())) {
            sb.append(truncate(req.getSelection().trim(), 180)).append(' ');
        }
        if (StringUtils.hasText(req.getPrecedingText())) {
            String pre = req.getPrecedingText().trim();
            sb.append(pre.length() > 180 ? pre.substring(pre.length() - 180) : pre);
        }
        return sb.toString().trim();
    }

    /**
     * 根据写作动作选择采样温度
     *
     * @param action 动作编码
     * @return 采样温度
     */
    private static double resolveTemperature(String action) {
        return switch (action) {
            case "critique", "condense" -> 0.3;
            case "polish", "outline" -> 0.55;
            case "brainstorm" -> 0.9;
            default -> 0.75;
        };
    }

    /**
     * 从编号列表或无序列表中解析候选条目数组
     *
     * @param content 模型输出正文
     * @return 候选列表
     */
    private static List<String> parseListOptions(String content) {
        if (!StringUtils.hasText(content)) {
            return List.of();
        }
        List<String> options = new ArrayList<>();
        for (String rawLine : content.split("\\n")) {
            String cleaned = rawLine.trim().replaceFirst("^([0-9]+[\\.、\\)）]|[-*•])\\s*", "").trim();
            if (cleaned.length() >= 4) {
                options.add(cleaned);
            }
        }
        return options;
    }

    /**
     * 宽松解析模型输出的 JSON（兼容 ```json 代码块包裹）
     *
     * @param raw 模型原始输出
     * @return JsonNode 或解析失败返回 null
     */
    private static JsonNode parseJsonLenient(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String text = raw.trim();
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            return JSON.readTree(text.substring(start, end + 1));
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * 从 JsonNode 读取字符串数组
     *
     * @param node JSON 数组节点
     * @return 非空字符串列表
     */
    private static List<String> readStringArray(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (JsonNode item : node) {
            String s = item.asString("").trim();
            if (!s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
    }

    /**
     * 从首尾段落组合启发式摘要
     *
     * @param paras 清洗后的段落列表
     * @return 摘要文本
     */
    private static String buildHeuristicSummary(List<String> paras) {
        if (paras.isEmpty()) {
            return "本章暂无正文摘要";
        }
        if (paras.size() == 1) {
            return truncate(paras.getFirst(), HEURISTIC_SUMMARY_MAX);
        }
        String merged = paras.getFirst() + " …… " + paras.getLast();
        return truncate(merged, HEURISTIC_SUMMARY_MAX);
    }

    /**
     * 截断超长文本
     *
     * @param text 原文
     * @param max  最大字符数
     * @return 截断后的文本
     */
    private static String truncate(String text, int max) {
        if (text == null || text.length() <= max) {
            return text;
        }
        return text.substring(0, max) + "…";
    }

    /**
     * 空串转 null
     *
     * @param value 原字符串
     * @return 非空字符串或 null
     */
    private static String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
