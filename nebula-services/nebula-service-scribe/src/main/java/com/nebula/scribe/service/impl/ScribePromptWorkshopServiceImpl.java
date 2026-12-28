package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.nebula.common.ai.util.AiTemplateUtils;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.ai.ScribeAiGateway;
import com.nebula.scribe.dto.PromptDistillRequest;
import com.nebula.scribe.dto.PromptFeedbackRequest;
import com.nebula.scribe.dto.PromptOptimizeRequest;
import com.nebula.scribe.dto.PromptWorkshopSaveRequest;
import com.nebula.scribe.entity.ScribePromptFeedback;
import com.nebula.scribe.entity.ScribePromptMeta;
import com.nebula.scribe.entity.ScribePromptVersion;
import com.nebula.scribe.mapper.ScribePromptFeedbackMapper;
import com.nebula.scribe.mapper.ScribePromptMetaMapper;
import com.nebula.scribe.mapper.ScribePromptVersionMapper;
import com.nebula.scribe.service.ScribePromptService;
import com.nebula.scribe.service.ScribePromptWorkshopService;
import com.nebula.scribe.vo.PromptFeedbackVO;
import com.nebula.scribe.vo.PromptVersionVO;
import com.nebula.scribe.vo.PromptWorkshopItemVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 写作台提示词工坊服务实现
 * 1. 基于平台共享表 {@code ai_prompt} 与扩展表 {@code scribe_prompt_meta} / {@code scribe_prompt_version} / {@code scribe_prompt_feedback}，提供多维分类、不可变版本快照、草稿发布与一键回滚
 * 2. 结合采纳率与精修缺陷反馈样本，通过 {@link ScribeAiGateway} 实现自动归类打标、AI 诊断生成 {@code vNext} 候选版及好词提炼成可复用模板（无大模型时优雅降级启发式处理）
 *
 * @date: 2026-12-27 23:32:00
 * @author xiangqian
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScribePromptWorkshopServiceImpl implements ScribePromptWorkshopService {

    /**
     * 合法创作阶段集合
     */
    private static final Set<String> VALID_STAGES = Set.of(
            "writing", "casting", "storyboard", "video", "review", "cover", "memory", "general");

    /**
     * 合法画风题材集合
     */
    private static final Set<String> VALID_STYLES = Set.of(
            "general", "cinematic_ancient", "modern_urban", "cyber_noir", "anime", "realistic");

    /**
     * 合法适配模型家族集合
     */
    private static final Set<String> VALID_MODELS = Set.of(
            "general", "llm", "gemini_image", "flux", "kling", "seedance");

    /**
     * 合法反馈类型集合
     */
    private static final Set<String> VALID_FEEDBACK_TYPES = Set.of(
            "adopted", "rejected", "refine_issue", "manual_note");

    /**
     * 占位符提取正则（提取 {@code {{var_name}}}）
     */
    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("\\{\\{\\s*([a-zA-Z0-9_.-]+)\\s*}}");

    /**
     * JSON 序列化器
     */
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * 底层提示词服务（读写 ai_prompt 与内置模板）
     */
    private final ScribePromptService promptService;

    /**
     * 提示词多维分类与指标 Mapper
     */
    private final ScribePromptMetaMapper metaMapper;

    /**
     * 提示词不可变版本快照 Mapper
     */
    private final ScribePromptVersionMapper versionMapper;

    /**
     * 提示词采纳与缺陷反馈 Mapper
     */
    private final ScribePromptFeedbackMapper feedbackMapper;

    /**
     * 动态大模型调用网关（自动路由作者 BYOK 或平台默认 LLM）
     */
    private final ScribeAiGateway aiGateway;

    /**
     * 按多维分类筛选提示词工坊模板列表并统计健康度概览
     *
     * @param stage       可选阶段过滤
     * @param style       可选画风过滤
     * @param modelFamily 可选适配模型过滤
     * @param status      可选状态过滤
     * @param keyword     可选关键词过滤
     * @return 列表与概览统计
     */
    @Override
    public Map<String, Object> listWorkshop(String stage,
                                            String style,
                                            String modelFamily,
                                            String status,
                                            String keyword) {
        List<Map<String, Object>> baseList = promptService.listTemplates(ScribePromptServiceImpl.SCRIBE_PREFIX, null);
        List<ScribePromptMeta> allMetas = metaMapper.selectList(null);
        Map<String, ScribePromptMeta> metaByCode = new HashMap<>();
        if (allMetas != null) {
            for (ScribePromptMeta meta : allMetas) {
                metaByCode.put(meta.getPromptCode(), meta);
            }
        }

        // 汇总各编码的版本数量与最新草稿版本号
        List<ScribePromptVersion> allVersions = versionMapper.selectList(
                new LambdaQueryWrapper<ScribePromptVersion>().orderByDesc(ScribePromptVersion::getVersionNo));
        Map<String, Integer> versionCountMap = new HashMap<>();
        Map<String, Integer> latestDraftMap = new HashMap<>();
        if (allVersions != null) {
            for (ScribePromptVersion v : allVersions) {
                versionCountMap.merge(v.getPromptCode(), 1, Integer::sum);
                if ("draft".equals(v.getStatus()) && !latestDraftMap.containsKey(v.getPromptCode())) {
                    latestDraftMap.put(v.getPromptCode(), v.getVersionNo());
                }
            }
        }

        String stageFilter = normalizeFilter(stage);
        String styleFilter = normalizeFilter(style);
        String modelFilter = normalizeFilter(modelFamily);
        String statusFilter = normalizeFilter(status);
        String kw = StringUtils.hasText(keyword) ? keyword.trim().toLowerCase(Locale.ROOT) : "";

        Map<String, Integer> stageCounts = new LinkedHashMap<>();
        int attentionCount = 0;
        int draftPromptCount = 0;
        List<PromptWorkshopItemVO> filtered = new ArrayList<>();

        for (Map<String, Object> base : baseList) {
            String code = str(base.get("promptCode"));
            ScribePromptMeta meta = metaByCode.get(code);
            PromptWorkshopItemVO vo = assembleItemVO(
                    base, meta, versionCountMap.getOrDefault(code, 1), latestDraftMap.get(code));

            stageCounts.merge(vo.getStage(), 1, Integer::sum);
            if ("attention".equals(vo.getHealthStatus())) {
                attentionCount++;
            }
            if (vo.getLatestDraftVersion() != null) {
                draftPromptCount++;
            }

            if (!stageFilter.isEmpty() && !stageFilter.equals(vo.getStage())) {
                continue;
            }
            if (!styleFilter.isEmpty() && !styleFilter.equals(vo.getStyle())) {
                continue;
            }
            if (!modelFilter.isEmpty() && !modelFilter.equals(vo.getModelFamily())) {
                continue;
            }
            if (!statusFilter.isEmpty() && !statusFilter.equals(vo.getStatus())) {
                continue;
            }
            if (!kw.isEmpty() && !matchesKeyword(vo, kw)) {
                continue;
            }
            filtered.add(vo);
        }

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("total", baseList.size());
        stats.put("filtered", filtered.size());
        stats.put("attentionCount", attentionCount);
        stats.put("draftCount", draftPromptCount);
        stats.put("byStage", stageCounts);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", filtered);
        result.put("stats", stats);
        return result;
    }

    /**
     * 获取单条提示词详情（含全部版本历史、最近反馈流水与缺陷标签聚合）
     *
     * @param promptCode 提示词编码
     * @return 模板完整视图
     */
    @Override
    public PromptWorkshopItemVO detail(String promptCode) {
        String code = requireScribeCode(promptCode);
        Map<String, Object> base = promptService.getAndRender(code, null);
        ScribePromptMeta meta = findMeta(code);

        List<ScribePromptVersion> versions = versionMapper.selectList(
                new LambdaQueryWrapper<ScribePromptVersion>()
                        .eq(ScribePromptVersion::getPromptCode, code)
                        .orderByDesc(ScribePromptVersion::getVersionNo));
        List<PromptVersionVO> versionVOs = versions == null ? new ArrayList<>() : versions.stream()
                .map(this::toVersionVO)
                .toList();

        Integer latestDraft = versionVOs.stream()
                .filter(v -> "draft".equals(v.getStatus()))
                .map(PromptVersionVO::getVersionNo)
                .findFirst()
                .orElse(null);

        PromptWorkshopItemVO vo = assembleItemVO(base, meta, Math.max(1, versionVOs.size()), latestDraft);
        // 若尚未落任何版本快照，合成当前生效基线 v1 供前端展示与对比
        if (versionVOs.isEmpty()) {
            PromptVersionVO baseline = new PromptVersionVO();
            baseline.setPromptCode(code);
            baseline.setVersionNo(1);
            baseline.setName(vo.getName());
            baseline.setRole(vo.getRole());
            baseline.setContent(vo.getContent());
            baseline.setNegativePrompt(vo.getNegativePrompt());
            baseline.setVariables(vo.getVariables());
            baseline.setRemark(vo.getRemark());
            baseline.setChangeLog("当前生效基线版本");
            baseline.setOrigin("database".equals(vo.getSource()) ? "manual" : "builtin");
            baseline.setStatus("active");
            baseline.setCreateTime(vo.getUpdateTime());
            vo.setVersions(List.of(baseline));
        } else {
            vo.setVersions(versionVOs);
        }

        List<ScribePromptFeedback> feedbacks = feedbackMapper.selectList(
                new LambdaQueryWrapper<ScribePromptFeedback>()
                        .eq(ScribePromptFeedback::getPromptCode, code)
                        .orderByDesc(ScribePromptFeedback::getCreateTime)
                        .last("LIMIT 50"));
        List<PromptFeedbackVO> feedbackVOs = feedbacks == null ? Collections.emptyList() : feedbacks.stream()
                .map(this::toFeedbackVO)
                .toList();
        vo.setFeedbacks(feedbackVOs);

        Map<String, Integer> issueCounts = new LinkedHashMap<>();
        for (PromptFeedbackVO fb : feedbackVOs) {
            if (StringUtils.hasText(fb.getIssueTag())) {
                issueCounts.merge(fb.getIssueTag(), 1, Integer::sum);
            }
        }
        vo.setIssueTagCounts(issueCounts);
        return vo;
    }

    /**
     * 新建或保存提示词模板（自动生成不可变版本快照，支持仅存草稿不动线上版）
     *
     * @param req 保存请求体
     * @return 更新后的模板完整视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PromptWorkshopItemVO save(PromptWorkshopSaveRequest req) {
        if (req == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请求体不能为空");
        }
        String code = requireScribeCode(req.getPromptCode());
        if (!StringUtils.hasText(req.getContent())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "提示词正文不能为空");
        }

        boolean saveAsDraft = Boolean.TRUE.equals(req.getSaveAsDraft());
        String role = StringUtils.hasText(req.getRole()) ? req.getRole().trim().toLowerCase(Locale.ROOT) : "user";
        String name = StringUtils.hasText(req.getName()) ? req.getName().trim() : code;
        String content = req.getContent().trim();
        List<Map<String, Object>> variables = (req.getVariables() != null && !req.getVariables().isEmpty())
                ? req.getVariables()
                : extractVariablesFromContent(content);
        String origin = StringUtils.hasText(req.getOrigin()) ? req.getOrigin().trim() : "manual";
        String changeLog = StringUtils.hasText(req.getChangeLog())
                ? req.getChangeLog().trim()
                : (saveAsDraft ? "保存为候选草稿" : "人工更新并发布");

        // 检查是否已有既有基线，若是首次有历史版本则先留存 v1 基线快照
        Map<String, Object> existingBase = tryGetExisting(code);
        ScribePromptMeta meta = findMeta(code);
        if (existingBase != null) {
            ensureBaselineVersion(code, existingBase, meta);
        }

        int nextVer = nextVersionNo(code);

        if (!saveAsDraft || existingBase == null) {
            // 新建首版或直接发布：写入共享表 ai_prompt，实时生效于全站与 MCP
            promptService.saveTemplate(code, name, role, content, variables, req.getRemark());
        }

        // 维护扩展分类元数据
        if (meta == null) {
            meta = createDefaultMetaEntity(code);
        }
        if (StringUtils.hasText(req.getStage())) {
            meta.setStage(validateEnum(req.getStage(), VALID_STAGES, "general"));
        }
        if (StringUtils.hasText(req.getStyle())) {
            meta.setStyle(validateEnum(req.getStyle(), VALID_STYLES, "general"));
        }
        if (StringUtils.hasText(req.getModelFamily())) {
            meta.setModelFamily(validateEnum(req.getModelFamily(), VALID_MODELS, "general"));
        }
        if (StringUtils.hasText(req.getScope())) {
            meta.setScope(req.getScope().trim());
        }
        if (req.getWorkId() != null) {
            meta.setWorkId(req.getWorkId());
        }
        if (req.getTags() != null) {
            meta.setTags(JSON.writeValueAsString(cleanTags(req.getTags())));
        }
        if (!saveAsDraft && req.getNegativePrompt() != null) {
            meta.setNegativePrompt(req.getNegativePrompt().trim());
        } else if (meta.getNegativePrompt() == null && req.getNegativePrompt() != null) {
            meta.setNegativePrompt(req.getNegativePrompt().trim());
        }
        if (StringUtils.hasText(req.getStatus())) {
            meta.setStatus(req.getStatus().trim());
        } else if (!StringUtils.hasText(meta.getStatus())) {
            meta.setStatus("active");
        }
        if (meta.getOwnerUserId() == null) {
            meta.setOwnerUserId(UserContext.getUserId());
        }

        String versionStatus = (saveAsDraft && existingBase != null) ? "draft" : "active";
        if ("active".equals(versionStatus)) {
            archiveActiveVersions(code);
            meta.setActiveVersion(nextVer);
        }

        upsertMeta(meta);

        ScribePromptVersion version = new ScribePromptVersion();
        version.setPromptCode(code);
        version.setVersionNo(nextVer);
        version.setName(name);
        version.setRole(role);
        version.setContent(content);
        version.setNegativePrompt(req.getNegativePrompt() != null ? req.getNegativePrompt().trim() : meta.getNegativePrompt());
        version.setVariables(JSON.writeValueAsString(variables));
        version.setRemark(req.getRemark());
        version.setChangeLog(changeLog);
        version.setOrigin(origin);
        version.setStatus(versionStatus);
        version.setOperatorId(UserContext.getUserId());
        versionMapper.insert(version);

        log.info("提示词工坊保存完成, promptCode={}, versionNo={}, status={}, origin={}",
                code, nextVer, versionStatus, origin);
        return detail(code);
    }

    /**
     * 激活指定草稿或历史版本为线上生效版本（同步写回共享表 {@code ai_prompt}）
     *
     * @param promptCode 提示词编码
     * @param versionNo  目标版本号
     * @return 切换后的模板完整视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PromptWorkshopItemVO activateVersion(String promptCode, Integer versionNo) {
        String code = requireScribeCode(promptCode);
        if (versionNo == null || versionNo < 1) {
            throw new BizException(HttpStatus.BAD_REQUEST, "版本号 versionNo 必须大于等于 1");
        }
        ScribePromptVersion target = versionMapper.selectOne(
                new LambdaQueryWrapper<ScribePromptVersion>()
                        .eq(ScribePromptVersion::getPromptCode, code)
                        .eq(ScribePromptVersion::getVersionNo, versionNo)
                        .last("LIMIT 1"));
        if (target == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "未找到版本 v" + versionNo);
        }

        List<Map<String, Object>> vars = parseVariables(target.getVariables());
        promptService.saveTemplate(code, target.getName(), target.getRole(), target.getContent(), vars, target.getRemark());

        archiveActiveVersions(code);
        versionMapper.update(null, new LambdaUpdateWrapper<ScribePromptVersion>()
                .eq(ScribePromptVersion::getId, target.getId())
                .set(ScribePromptVersion::getStatus, "active"));

        ScribePromptMeta meta = findMeta(code);
        if (meta == null) {
            meta = createDefaultMetaEntity(code);
        }
        meta.setActiveVersion(versionNo);
        meta.setStatus("active");
        if (target.getNegativePrompt() != null) {
            meta.setNegativePrompt(target.getNegativePrompt());
        }
        upsertMeta(meta);

        log.info("提示词版本已切换生效, promptCode={}, activeVersion={}", code, versionNo);
        return detail(code);
    }

    /**
     * 记录提示词采纳、淘汰或精修缺陷反馈并累计指标
     *
     * @param promptCode 提示词编码
     * @param req        反馈请求体
     * @return 新建反馈视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PromptFeedbackVO recordFeedback(String promptCode, PromptFeedbackRequest req) {
        String code = requireScribeCode(promptCode);
        if (req == null || !StringUtils.hasText(req.getFeedbackType())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "反馈类型 feedbackType 不能为空");
        }
        String type = req.getFeedbackType().trim().toLowerCase(Locale.ROOT);
        if (!VALID_FEEDBACK_TYPES.contains(type)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "不支持的反馈类型: " + type);
        }
        // 确保目标提示词存在
        promptService.getAndRender(code, null);

        ScribePromptMeta meta = findMeta(code);
        if (meta == null) {
            meta = createDefaultMetaEntity(code);
        }
        int effectiveVer = req.getVersionNo() != null
                ? req.getVersionNo()
                : (meta.getActiveVersion() != null ? meta.getActiveVersion() : 1);

        String issueTag = StringUtils.hasText(req.getIssueTag())
                ? req.getIssueTag().trim()
                : ("refine_issue".equals(type) || "rejected".equals(type) ? inferIssueTag(req.getFeedbackText()) : null);

        ScribePromptFeedback fb = new ScribePromptFeedback();
        fb.setPromptCode(code);
        fb.setVersionNo(effectiveVer);
        fb.setFeedbackType(type);
        fb.setIssueTag(issueTag);
        fb.setFeedbackText(StringUtils.hasText(req.getFeedbackText()) ? req.getFeedbackText().trim() : null);
        fb.setWorkId(req.getWorkId());
        fb.setUserId(UserContext.getUserId());
        feedbackMapper.insert(fb);

        if ("adopted".equals(type)) {
            meta.setAdoptedCount(safeInt(meta.getAdoptedCount()) + 1);
        } else if ("rejected".equals(type)) {
            meta.setRejectedCount(safeInt(meta.getRejectedCount()) + 1);
        } else if ("refine_issue".equals(type)) {
            meta.setRefineCount(safeInt(meta.getRefineCount()) + 1);
        }
        upsertMeta(meta);

        log.info("提示词反馈已记录, promptCode={}, versionNo={}, type={}, issueTag={}",
                code, effectiveVer, type, issueTag);
        return toFeedbackVO(fb);
    }

    /**
     * 调用 AI（无模型时启发式降级）自动分析提示词并更新 stage / style / modelFamily / tags
     *
     * @param promptCode 提示词编码
     * @return 更新后的模板视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PromptWorkshopItemVO autoClassify(String promptCode) {
        String code = requireScribeCode(promptCode);
        Map<String, Object> base = promptService.getAndRender(code, null);
        ScribePromptMeta meta = findMeta(code);
        if (meta == null) {
            meta = createDefaultMetaEntity(code);
        }

        String name = str(base.get("name"));
        String content = str(base.get("content"));
        String remark = str(base.get("remark"));

        boolean usedAi = false;
        if (aiGateway != null && aiGateway.isAvailable()) {
            try {
                String systemPrompt = """
                        你是提示词资产分类专家。请根据输入的提示词编码、名称与正文，输出严格 JSON（不要附加 Markdown 代码块或多余解释）：
                        {
                          "stage": "writing|casting|storyboard|video|review|cover|memory|general",
                          "style": "general|cinematic_ancient|modern_urban|cyber_noir|anime|realistic",
                          "modelFamily": "general|llm|gemini_image|flux|kling|seedance",
                          "tags": ["标签1","标签2","标签3"],
                          "negativePrompt": "如适用生图/视频可补充推荐负向词，否则留空字符串"
                        }
                        """;
                String userPrompt = "promptCode: " + code + "\nname: " + name + "\nremark: " + remark + "\ncontent:\n" + content;
                ScribeAiGateway.AiCompletion completion = aiGateway.complete(systemPrompt, userPrompt, 0.2, 600);
                JsonNode node = parseJsonObject(completion.content());
                if (node != null && node.isObject()) {
                    meta.setStage(validateEnum(node.path("stage").asString(""), VALID_STAGES, meta.getStage()));
                    meta.setStyle(validateEnum(node.path("style").asString(""), VALID_STYLES, meta.getStyle()));
                    meta.setModelFamily(validateEnum(node.path("modelFamily").asString(""), VALID_MODELS, meta.getModelFamily()));
                    List<String> tags = readStringList(node.path("tags"));
                    if (!tags.isEmpty()) {
                        meta.setTags(JSON.writeValueAsString(cleanTags(tags)));
                    }
                    String neg = node.path("negativePrompt").asString("").trim();
                    if (StringUtils.hasText(neg) && !StringUtils.hasText(meta.getNegativePrompt())) {
                        meta.setNegativePrompt(neg);
                    }
                    usedAi = true;
                }
            } catch (Exception e) {
                log.warn("AI 自动归类提示词调用失败，降级规则归类, promptCode={}, reason={}", code, e.getMessage());
            }
        }

        if (!usedAi) {
            ScribePromptMeta heuristic = createDefaultMetaEntity(code);
            meta.setStage(inferStageFromText(code, content, heuristic.getStage()));
            meta.setStyle(inferStyleFromText(content, heuristic.getStyle()));
            meta.setModelFamily(inferModelFromText(code, content, heuristic.getModelFamily()));
            if (!StringUtils.hasText(meta.getTags())) {
                meta.setTags(heuristic.getTags());
            }
        }

        upsertMeta(meta);
        log.info("提示词自动归类完成, promptCode={}, usedAi={}, stage={}, style={}, modelFamily={}",
                code, usedAi, meta.getStage(), meta.getStyle(), meta.getModelFamily());
        return detail(code);
    }

    /**
     * 综合当前模板与历史反馈样本，生成一条 {@code draft} 候选优化版本（不静默覆盖线上生效版）
     *
     * @param promptCode 提示词编码
     * @param req        优化目标与补充约束
     * @return 新创建的候选草稿版本视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PromptVersionVO optimizeWithAi(String promptCode, PromptOptimizeRequest req) {
        String code = requireScribeCode(promptCode);
        Map<String, Object> base = promptService.getAndRender(code, null);
        ScribePromptMeta meta = findMeta(code);
        if (meta == null) {
            meta = createDefaultMetaEntity(code);
        }
        ensureBaselineVersion(code, base, meta);

        List<ScribePromptFeedback> recentFeedbacks = feedbackMapper.selectList(
                new LambdaQueryWrapper<ScribePromptFeedback>()
                        .eq(ScribePromptFeedback::getPromptCode, code)
                        .orderByDesc(ScribePromptFeedback::getCreateTime)
                        .last("LIMIT 20"));

        String currentName = str(base.get("name"));
        String currentRole = str(base.get("role"));
        String currentContent = str(base.get("content"));
        String currentNeg = meta.getNegativePrompt() != null ? meta.getNegativePrompt() : "";
        String goal = req != null && StringUtils.hasText(req.getGoal()) ? req.getGoal().trim() : "结合历史精修反馈消除常见瑕疵，提升首次出图/输出稳定度";
        String extra = req != null && StringUtils.hasText(req.getExtraGuidance()) ? req.getExtraGuidance().trim() : "";

        String improvedContent = null;
        String improvedNeg = currentNeg;
        String changeLog = null;
        List<String> suggestedTags = null;
        boolean usedAi = false;

        if (aiGateway != null && aiGateway.isAvailable()) {
            try {
                String systemPrompt = """
                        你是资深短剧与长篇小说 Prompt 工程优化专家。
                        请基于「当前提示词模板」「历史用户精修反馈与缺陷」以及「本次优化目标」，给出针对性的增量优化版模板。
                        严格要求：
                        1. 必须完整保留原有所有 {{变量名}} 占位符，不要随意删改变量名，以免破坏上游调用；
                        2. 针对高频缺陷（如手部畸变、脸部不一致、画面文字/水印、光影平淡、节奏拖沓等）给出明确可执行约束；
                        3. 严格输出 JSON（不要附带 Markdown 代码块或多余文字）：
                        {
                          "improvedContent": "优化后的完整模板正文",
                          "improvedNegativePrompt": "优化后的负向排除词（如不涉及生图可留空）",
                          "changeLog": "简明扼要说明本次修复了哪些问题、做了哪些改进（80字内）",
                          "suggestedTags": ["标签1","标签2"]
                        }
                        """;
                StringBuilder userPrompt = new StringBuilder();
                userPrompt.append("【提示词编码】").append(code).append("（").append(currentName).append("）\n");
                userPrompt.append("【当前分类】stage=").append(meta.getStage())
                        .append(", style=").append(meta.getStyle())
                        .append(", modelFamily=").append(meta.getModelFamily()).append("\n");
                userPrompt.append("【当前指标】采纳=").append(safeInt(meta.getAdoptedCount()))
                        .append(", 淘汰=").append(safeInt(meta.getRejectedCount()))
                        .append(", 精修改图=").append(safeInt(meta.getRefineCount())).append("\n");
                userPrompt.append("【优化目标】").append(goal).append("\n");
                if (StringUtils.hasText(extra)) {
                    userPrompt.append("【补充要求】").append(extra).append("\n");
                }
                if (recentFeedbacks != null && !recentFeedbacks.isEmpty()) {
                    userPrompt.append("【历史精修与评审反馈样本】\n");
                    for (ScribePromptFeedback fb : recentFeedbacks) {
                        if (StringUtils.hasText(fb.getFeedbackText()) || StringUtils.hasText(fb.getIssueTag())) {
                            userPrompt.append("- [").append(fb.getFeedbackType());
                            if (StringUtils.hasText(fb.getIssueTag())) {
                                userPrompt.append("/").append(fb.getIssueTag());
                            }
                            userPrompt.append("] ").append(str(fb.getFeedbackText())).append("\n");
                        }
                    }
                }
                userPrompt.append("【当前模板正文】\n").append(currentContent).append("\n");
                if (StringUtils.hasText(currentNeg)) {
                    userPrompt.append("【当前负向词】\n").append(currentNeg).append("\n");
                }

                ScribeAiGateway.AiCompletion completion = aiGateway.complete(systemPrompt, userPrompt.toString(), 0.35, 1600);
                JsonNode node = parseJsonObject(completion.content());
                if (node != null && node.isObject() && StringUtils.hasText(node.path("improvedContent").asString(""))) {
                    improvedContent = node.path("improvedContent").asString("").trim();
                    String neg = node.path("improvedNegativePrompt").asString("").trim();
                    if (StringUtils.hasText(neg)) {
                        improvedNeg = neg;
                    }
                    changeLog = node.path("changeLog").asString("AI 结合历史反馈生成的优化候选版").trim();
                    suggestedTags = readStringList(node.path("suggestedTags"));
                    usedAi = true;
                }
            } catch (Exception e) {
                log.warn("AI 优化提示词调用失败，启用规则增强降级, promptCode={}, reason={}", code, e.getMessage());
            }
        }

        if (!StringUtils.hasText(improvedContent)) {
            // 规则降级：根据历史精修缺陷标签与目标自动追加针对性质量护栏
            HeuristicOptimizeResult fallback = buildHeuristicOptimization(currentContent, currentNeg, goal, recentFeedbacks);
            improvedContent = fallback.content();
            improvedNeg = fallback.negativePrompt();
            changeLog = fallback.changeLog();
        }

        if (suggestedTags != null && !suggestedTags.isEmpty() && (req == null || !Boolean.FALSE.equals(req.getAutoClassify()))) {
            Set<String> mergedTags = new LinkedHashSet<>(parseTags(meta.getTags()));
            mergedTags.addAll(cleanTags(suggestedTags));
            meta.setTags(JSON.writeValueAsString(new ArrayList<>(mergedTags)));
            upsertMeta(meta);
        } else {
            upsertMeta(meta);
        }

        int nextVer = nextVersionNo(code);
        List<Map<String, Object>> vars = extractVariablesFromContent(improvedContent);

        ScribePromptVersion draft = new ScribePromptVersion();
        draft.setPromptCode(code);
        draft.setVersionNo(nextVer);
        draft.setName(currentName);
        draft.setRole(StringUtils.hasText(currentRole) ? currentRole : "user");
        draft.setContent(improvedContent);
        draft.setNegativePrompt(improvedNeg);
        draft.setVariables(JSON.writeValueAsString(vars));
        draft.setRemark(str(base.get("remark")));
        draft.setChangeLog(changeLog);
        draft.setOrigin("ai_optimize");
        draft.setStatus("draft");
        draft.setOperatorId(UserContext.getUserId());
        versionMapper.insert(draft);

        log.info("提示词候选优化版已生成（draft）, promptCode={}, versionNo={}, usedAi={}", code, nextVer, usedAi);
        return toVersionVO(draft);
    }

    /**
     * 将一段具体成功的提示词或精修指令提炼为参数化可复用模板
     *
     * @param req 提炼请求体
     * @return 提炼预览结果及可选落库后的模板详情
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> distillPrompt(PromptDistillRequest req) {
        if (req == null || !StringUtils.hasText(req.getRawPrompt())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "待提炼的原始提示词不能为空");
        }
        String rawPrompt = req.getRawPrompt().trim();
        String instruction = StringUtils.hasText(req.getInstruction()) ? req.getInstruction().trim() : "";

        String suggestedCode = StringUtils.hasText(req.getTargetPromptCode())
                ? requireScribeCode(req.getTargetPromptCode())
                : "scribe.custom." + Long.toString(System.currentTimeMillis() % 100000);
        String suggestedName = StringUtils.hasText(req.getTargetName()) ? req.getTargetName().trim() : "提炼复用模板";
        String stage = StringUtils.hasText(req.getStage())
                ? validateEnum(req.getStage(), VALID_STAGES, "general")
                : inferStageFromText(suggestedCode, rawPrompt, "storyboard");
        String style = StringUtils.hasText(req.getStyle())
                ? validateEnum(req.getStyle(), VALID_STYLES, "general")
                : inferStyleFromText(rawPrompt, "general");
        String modelFamily = StringUtils.hasText(req.getModelFamily())
                ? validateEnum(req.getModelFamily(), VALID_MODELS, "general")
                : inferModelFromText(suggestedCode, rawPrompt, "gemini_image");
        String templateContent = null;
        String negativePrompt = "";
        String remark = "由实际创作中的成功提示词提炼沉淀";
        List<String> tags = new ArrayList<>(List.of("好词提炼"));
        boolean usedAi = false;

        if (aiGateway != null && aiGateway.isAvailable()) {
            try {
                String systemPrompt = """
                        你是提示词资产提炼专家。请将用户输入的一段具体创作/生图提示词抽象为通用的参数化模板：
                        1. 把具体人名、场景名、服饰细节、核心动作抽离为清晰的英文蛇形命名占位符（如 {{character_name}}、{{visual_action}}、{{style_prompt}}）；
                        2. 保留其中经过验证的构图、光影与质量约束词；
                        3. 严格输出 JSON（不带 Markdown 代码块）：
                        {
                          "name": "建议中文模板名称（20字内）",
                          "stage": "writing|casting|storyboard|video|review|cover|memory|general",
                          "style": "general|cinematic_ancient|modern_urban|cyber_noir|anime|realistic",
                          "modelFamily": "general|llm|gemini_image|flux|kling|seedance",
                          "content": "带 {{变量名}} 占位符的完整模板正文",
                          "negativePrompt": "建议负向词（无则空串）",
                          "tags": ["标签1","标签2"],
                          "remark": "适用场景一句话说明"
                        }
                        """;
                String userPrompt = "原始提示词：\n" + rawPrompt
                        + (StringUtils.hasText(instruction) ? "\n有效精修经验：\n" + instruction : "");
                ScribeAiGateway.AiCompletion completion = aiGateway.complete(systemPrompt, userPrompt, 0.3, 1400);
                JsonNode node = parseJsonObject(completion.content());
                if (node != null && node.isObject() && StringUtils.hasText(node.path("content").asString(""))) {
                    templateContent = node.path("content").asString("").trim();
                    if (!StringUtils.hasText(req.getTargetName()) && StringUtils.hasText(node.path("name").asString(""))) {
                        suggestedName = node.path("name").asString("").trim();
                    }
                    stage = validateEnum(node.path("stage").asString(""), VALID_STAGES, stage);
                    style = validateEnum(node.path("style").asString(""), VALID_STYLES, style);
                    modelFamily = validateEnum(node.path("modelFamily").asString(""), VALID_MODELS, modelFamily);
                    negativePrompt = node.path("negativePrompt").asString("").trim();
                    if (StringUtils.hasText(node.path("remark").asString(""))) {
                        remark = node.path("remark").asString("").trim();
                    }
                    List<String> aiTags = readStringList(node.path("tags"));
                    if (!aiTags.isEmpty()) {
                        tags = cleanTags(aiTags);
                    }
                    usedAi = true;
                }
            } catch (Exception e) {
                log.warn("AI 好词提炼模板调用失败，降级本地模板化, reason={}", e.getMessage());
            }
        }

        if (!StringUtils.hasText(templateContent)) {
            StringBuilder sb = new StringBuilder();
            sb.append("画幅 {{aspect_ratio}}，全剧画风基调：{{style_prompt}}。\n");
            sb.append("主体与核心画面：{{subject_action}}\n");
            sb.append("参考高质量视觉规范：").append(rawPrompt);
            if (StringUtils.hasText(instruction)) {
                sb.append("\n关键质量约束：").append(instruction);
            }
            templateContent = sb.toString();
        }

        List<Map<String, Object>> variables = extractVariablesFromContent(templateContent);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("promptCode", suggestedCode);
        result.put("name", suggestedName);
        result.put("role", "user");
        result.put("stage", stage);
        result.put("style", style);
        result.put("modelFamily", modelFamily);
        result.put("content", templateContent);
        result.put("negativePrompt", negativePrompt);
        result.put("variables", variables);
        result.put("tags", tags);
        result.put("remark", remark);
        result.put("usedAi", usedAi);

        if (Boolean.TRUE.equals(req.getSaveAsDraft())) {
            PromptWorkshopSaveRequest saveReq = new PromptWorkshopSaveRequest();
            saveReq.setPromptCode(suggestedCode);
            saveReq.setName(suggestedName);
            saveReq.setRole("user");
            saveReq.setContent(templateContent);
            saveReq.setNegativePrompt(negativePrompt);
            saveReq.setVariables(variables);
            saveReq.setRemark(remark);
            saveReq.setStage(stage);
            saveReq.setStyle(style);
            saveReq.setModelFamily(modelFamily);
            saveReq.setTags(tags);
            saveReq.setChangeLog("由优质实战提示词一键提炼沉淀");
            saveReq.setOrigin("distill");
            saveReq.setSaveAsDraft(true);
            result.put("saved", save(saveReq));
        }
        return result;
    }

    /**
     * 使用测试变量实时预览渲染指定提示词模板
     *
     * @param promptCode 提示词编码
     * @param variables  测试变量映射
     * @return 渲染结果映射
     */
    @Override
    public Map<String, Object> previewRender(String promptCode, Map<String, Object> variables) {
        String code = requireScribeCode(promptCode);
        Map<String, Object> vars = variables != null ? variables : Collections.emptyMap();
        Map<String, Object> view = promptService.getAndRender(code, vars);
        ScribePromptMeta meta = findMeta(code);
        String raw = str(view.get("content"));
        String rendered = vars.isEmpty() ? raw : AiTemplateUtils.render(raw, vars);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("promptCode", code);
        out.put("renderedContent", rendered);
        out.put("negativePrompt", meta != null ? str(meta.getNegativePrompt()) : "");
        return out;
    }

    // ----------------------------------------------------------------- 私有辅助方法

    /**
     * 组装提示词工坊单项 VO
     *
     * @param base               ai_prompt 或内置模板视图
     * @param meta               扩展元数据（可为空）
     * @param versionCount       版本总数
     * @param latestDraftVersion 最新待审草稿版本号（可为空）
     * @return 工坊视图对象
     */
    @SuppressWarnings("unchecked")
    private PromptWorkshopItemVO assembleItemVO(Map<String, Object> base,
                                                ScribePromptMeta meta,
                                                int versionCount,
                                                Integer latestDraftVersion) {
        String code = str(base.get("promptCode"));
        ScribePromptMeta effective = meta != null ? meta : createDefaultMetaEntity(code);

        PromptWorkshopItemVO vo = new PromptWorkshopItemVO();
        vo.setId(base.get("id") != null ? String.valueOf(base.get("id")) : null);
        vo.setPromptCode(code);
        vo.setName(str(base.get("name")));
        vo.setRole(str(base.get("role")));
        vo.setContent(str(base.get("content")));
        vo.setNegativePrompt(effective.getNegativePrompt() != null ? effective.getNegativePrompt() : "");
        vo.setRemark(str(base.get("remark")));
        vo.setSource(str(base.get("source")));
        Object vars = base.get("variables");
        if (vars instanceof List<?> list) {
            List<Map<String, Object>> typed = new ArrayList<>(list.size());
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    typed.add((Map<String, Object>) m);
                }
            }
            vo.setVariables(typed);
        } else {
            vo.setVariables(Collections.emptyList());
        }

        vo.setStage(StringUtils.hasText(effective.getStage()) ? effective.getStage() : "general");
        vo.setStyle(StringUtils.hasText(effective.getStyle()) ? effective.getStyle() : "general");
        vo.setModelFamily(StringUtils.hasText(effective.getModelFamily()) ? effective.getModelFamily() : "general");
        vo.setScope(StringUtils.hasText(effective.getScope()) ? effective.getScope() : "platform");
        vo.setWorkId(effective.getWorkId() != null ? String.valueOf(effective.getWorkId()) : null);
        vo.setTags(parseTags(effective.getTags()));
        vo.setStatus(StringUtils.hasText(effective.getStatus()) ? effective.getStatus() : "active");
        vo.setActiveVersion(effective.getActiveVersion() != null ? effective.getActiveVersion() : 1);
        vo.setLatestDraftVersion(latestDraftVersion);
        vo.setVersionCount(versionCount);

        int adopted = safeInt(effective.getAdoptedCount());
        int rejected = safeInt(effective.getRejectedCount());
        int refine = safeInt(effective.getRefineCount());
        vo.setAdoptedCount(adopted);
        vo.setRejectedCount(rejected);
        vo.setRefineCount(refine);

        int decided = adopted + rejected;
        Integer rate = decided > 0 ? (int) Math.round(adopted * 100.0d / decided) : null;
        vo.setAdoptionRate(rate);
        if (refine >= 3 || (rate != null && rate < 50 && decided >= 3)) {
            vo.setHealthStatus("attention");
        } else if (decided > 0 || refine > 0) {
            vo.setHealthStatus("healthy");
        } else {
            vo.setHealthStatus("unrated");
        }
        vo.setUpdateTime(effective.getUpdateTime());
        return vo;
    }

    /**
     * 若目标编码尚未记录任何历史版本，先将当前生效内容落为 v1 基线快照以便对比与回滚
     *
     * @param code 提示词编码
     * @param base 当前生效视图
     * @param meta 扩展元数据
     */
    private void ensureBaselineVersion(String code, Map<String, Object> base, ScribePromptMeta meta) {
        Long count = versionMapper.selectCount(
                new LambdaQueryWrapper<ScribePromptVersion>().eq(ScribePromptVersion::getPromptCode, code));
        if (count != null && count > 0) {
            return;
        }
        ScribePromptVersion v1 = new ScribePromptVersion();
        v1.setPromptCode(code);
        v1.setVersionNo(1);
        v1.setName(str(base.get("name")));
        v1.setRole(StringUtils.hasText(str(base.get("role"))) ? str(base.get("role")) : "user");
        v1.setContent(str(base.get("content")));
        v1.setNegativePrompt(meta != null ? meta.getNegativePrompt() : null);
        v1.setVariables(JSON.writeValueAsString(base.get("variables") != null ? base.get("variables") : Collections.emptyList()));
        v1.setRemark(str(base.get("remark")));
        v1.setChangeLog("初始基线版本");
        v1.setOrigin("database".equals(str(base.get("source"))) ? "manual" : "builtin");
        v1.setStatus("active");
        versionMapper.insert(v1);
    }

    /**
     * 将某编码当前所有 active 版本归档为 archived
     *
     * @param code 提示词编码
     */
    private void archiveActiveVersions(String code) {
        versionMapper.update(null, new LambdaUpdateWrapper<ScribePromptVersion>()
                .eq(ScribePromptVersion::getPromptCode, code)
                .eq(ScribePromptVersion::getStatus, "active")
                .set(ScribePromptVersion::getStatus, "archived"));
    }

    /**
     * 计算指定编码下一个递增版本号
     *
     * @param code 提示词编码
     * @return 下一个版本号
     */
    private int nextVersionNo(String code) {
        ScribePromptVersion latest = versionMapper.selectOne(
                new LambdaQueryWrapper<ScribePromptVersion>()
                        .eq(ScribePromptVersion::getPromptCode, code)
                        .orderByDesc(ScribePromptVersion::getVersionNo)
                        .last("LIMIT 1"));
        return latest == null || latest.getVersionNo() == null ? 1 : latest.getVersionNo() + 1;
    }

    /**
     * 按编码查询扩展元数据
     *
     * @param code 提示词编码
     * @return 元数据实体或 null
     */
    private ScribePromptMeta findMeta(String code) {
        return metaMapper.selectOne(
                new LambdaQueryWrapper<ScribePromptMeta>()
                        .eq(ScribePromptMeta::getPromptCode, code)
                        .last("LIMIT 1"));
    }

    /**
     * 新增或更新扩展元数据
     *
     * @param meta 扩展元数据实体
     */
    private void upsertMeta(ScribePromptMeta meta) {
        if (meta.getId() == null) {
            metaMapper.insert(meta);
        } else {
            metaMapper.updateById(meta);
        }
    }

    /**
     * 安全尝试读取已有模板（不存在时返回 null）
     *
     * @param code 提示词编码
     * @return 模板视图或 null
     */
    private Map<String, Object> tryGetExisting(String code) {
        try {
            return promptService.getAndRender(code, null);
        } catch (BizException e) {
            return null;
        }
    }

    /**
     * 根据提示词编码推断默认多维分类元数据
     *
     * @param code 提示词编码
     * @return 带默认分类的元数据实体
     */
    private ScribePromptMeta createDefaultMetaEntity(String code) {
        ScribePromptMeta meta = new ScribePromptMeta();
        meta.setPromptCode(code);
        meta.setScope("platform");
        meta.setStatus("active");
        meta.setActiveVersion(1);
        meta.setAdoptedCount(0);
        meta.setRejectedCount(0);
        meta.setRefineCount(0);
        meta.setStyle("general");

        if (code.startsWith("scribe.image.casting.")) {
            meta.setStage("casting");
            meta.setModelFamily("gemini_image");
            meta.setTags(JSON.writeValueAsString(List.of("视觉定妆", "角色一致性")));
            meta.setNegativePrompt("多手指, 肢体畸变, 画面模糊, 拼贴分格, 水印文字, 塑料感");
        } else if (code.startsWith("scribe.image.storyboard.")) {
            meta.setStage("storyboard");
            meta.setModelFamily("gemini_image");
            meta.setTags(JSON.writeValueAsString(List.of("分镜首帧", "电影光影")));
            meta.setNegativePrompt("字幕文字, 水印, 多格漫画, 多余手指, 脸部崩坏, 过度曝光");
        } else if (code.startsWith("scribe.image.episode.cover")) {
            meta.setStage("cover");
            meta.setModelFamily("gemini_image");
            meta.setTags(JSON.writeValueAsString(List.of("竖版封面", "9:16")));
            meta.setNegativePrompt("自带文字, Logo水印, 低清晰度, 构图杂乱");
        } else if (code.startsWith("scribe.video.")) {
            meta.setStage("video");
            meta.setModelFamily("kling");
            meta.setTags(JSON.writeValueAsString(List.of("图生视频", "动静分离", "运镜控制")));
            meta.setNegativePrompt("画面融化, 多余手指, 肢体穿模, 镜头剧烈抖动, 人物变形, 字幕文字, 水印");
        } else if (code.startsWith("scribe.storyboard.")) {
            meta.setStage("storyboard");
            meta.setModelFamily("llm");
            meta.setTags(JSON.writeValueAsString(List.of("分镜拆镜", "短剧节奏")));
        } else if (code.startsWith("scribe.review.")) {
            meta.setStage("review");
            meta.setModelFamily("llm");
            meta.setTags(JSON.writeValueAsString(List.of("防吃书", "多模态审图")));
        } else if (code.startsWith("scribe.memory.")) {
            meta.setStage("memory");
            meta.setModelFamily("llm");
            meta.setTags(JSON.writeValueAsString(List.of("L1/L2记忆", "伏笔追踪")));
        } else if (code.startsWith("scribe.writing.")) {
            meta.setStage("writing");
            meta.setModelFamily("llm");
            meta.setTags(JSON.writeValueAsString(List.of("长篇续写", "四层记忆")));
        } else {
            meta.setStage("general");
            meta.setModelFamily("general");
            meta.setTags("[]");
        }
        return meta;
    }

    /**
     * 启发式规则优化降级实现（当大模型离线时根据反馈标签与目标增量加固提示词）
     *
     * @param currentContent  当前正文
     * @param currentNeg      当前负向词
     * @param goal            优化目标
     * @param recentFeedbacks 历史反馈列表
     * @return 规则优化结果
     */
    private HeuristicOptimizeResult buildHeuristicOptimization(String currentContent,
                                                               String currentNeg,
                                                               String goal,
                                                               List<ScribePromptFeedback> recentFeedbacks) {
        Set<String> issueTags = new LinkedHashSet<>();
        if (recentFeedbacks != null) {
            for (ScribePromptFeedback fb : recentFeedbacks) {
                if (StringUtils.hasText(fb.getIssueTag())) {
                    issueTags.add(fb.getIssueTag());
                }
            }
        }
        List<String> guards = new ArrayList<>();
        List<String> negAdditions = new ArrayList<>();
        if (issueTags.contains("hands_anatomy")) {
            guards.add("严格保持人物手部与五指自然解剖结构，避免粘连或多余手指");
            negAdditions.add("多手指, 畸形手掌, 肢体扭曲");
        }
        if (issueTags.contains("face_consistency")) {
            guards.add("高度锁定参考图人物五官比例、眉眼特征与发型轮廓，避免跨镜换脸");
            negAdditions.add("五官崩坏, 跨镜跑脸");
        }
        if (issueTags.contains("lighting")) {
            guards.add("增强主辅光层次与冷暖色温对比，保留高光与暗部皮肤纹理细节");
            negAdditions.add("死黑欠曝, 惨白过曝, 平面平光");
        }
        if (issueTags.contains("text_artifact")) {
            guards.add("严禁生成任何画面内文字、字幕条、Logo 或伪水印");
            negAdditions.add("随机文字, 字幕, Logo水印");
        }
        if (guards.isEmpty()) {
            guards.add("聚焦优化目标：" + goal);
        }

        String updatedContent = currentContent + "\n质量强化约束：" + String.join("；", guards) + "。";
        String updatedNeg = currentNeg;
        if (!negAdditions.isEmpty()) {
            String extraNeg = String.join(", ", negAdditions);
            updatedNeg = StringUtils.hasText(currentNeg) ? currentNeg + ", " + extraNeg : extraNeg;
        }
        String changeLog = "基于 " + (recentFeedbacks != null ? recentFeedbacks.size() : 0)
                + " 条历史反馈补充质量约束：" + String.join("、", issueTags.isEmpty() ? List.of(goal) : issueTags);
        if (changeLog.length() > 500) {
            changeLog = changeLog.substring(0, 500);
        }
        return new HeuristicOptimizeResult(updatedContent, updatedNeg, changeLog);
    }

    /**
     * 将版本实体转为视图对象
     *
     * @param v 版本实体
     * @return 版本 VO
     */
    private PromptVersionVO toVersionVO(ScribePromptVersion v) {
        PromptVersionVO vo = new PromptVersionVO();
        vo.setId(v.getId() != null ? String.valueOf(v.getId()) : null);
        vo.setPromptCode(v.getPromptCode());
        vo.setVersionNo(v.getVersionNo());
        vo.setName(v.getName());
        vo.setRole(v.getRole());
        vo.setContent(v.getContent());
        vo.setNegativePrompt(v.getNegativePrompt());
        vo.setVariables(parseVariables(v.getVariables()));
        vo.setRemark(v.getRemark());
        vo.setChangeLog(v.getChangeLog());
        vo.setOrigin(v.getOrigin());
        vo.setStatus(v.getStatus());
        vo.setCreateTime(v.getCreateTime());
        return vo;
    }

    /**
     * 将反馈实体转为视图对象
     *
     * @param fb 反馈实体
     * @return 反馈 VO
     */
    private PromptFeedbackVO toFeedbackVO(ScribePromptFeedback fb) {
        PromptFeedbackVO vo = new PromptFeedbackVO();
        vo.setId(fb.getId() != null ? String.valueOf(fb.getId()) : null);
        vo.setPromptCode(fb.getPromptCode());
        vo.setVersionNo(fb.getVersionNo());
        vo.setFeedbackType(fb.getFeedbackType());
        vo.setIssueTag(fb.getIssueTag());
        vo.setFeedbackText(fb.getFeedbackText());
        vo.setWorkId(fb.getWorkId() != null ? String.valueOf(fb.getWorkId()) : null);
        vo.setCreateTime(fb.getCreateTime());
        return vo;
    }

    /**
     * 自动从模板正文提取 {@code {{var}}} 变量声明列表
     *
     * @param content 模板正文
     * @return 变量声明数组
     */
    private static List<Map<String, Object>> extractVariablesFromContent(String content) {
        if (!StringUtils.hasText(content)) {
            return Collections.emptyList();
        }
        Set<String> seen = new LinkedHashSet<>();
        Matcher matcher = PLACEHOLDER_PATTERN.matcher(content);
        while (matcher.find()) {
            seen.add(matcher.group(1));
        }
        List<Map<String, Object>> vars = new ArrayList<>(seen.size());
        for (String name : seen) {
            Map<String, Object> spec = new LinkedHashMap<>();
            spec.put("name", name);
            spec.put("type", "string");
            spec.put("required", true);
            spec.put("description", "模板变量 " + name);
            vars.add(spec);
        }
        return vars;
    }

    /**
     * 根据精修反馈文本自动归类常见缺陷标签
     *
     * @param text 精修反馈文本
     * @return 缺陷标签编码
     */
    private static String inferIssueTag(String text) {
        if (!StringUtils.hasText(text)) {
            return "other";
        }
        String t = text.toLowerCase(Locale.ROOT);
        if (t.contains("手") || t.contains("指") || t.contains("finger") || t.contains("hand")) {
            return "hands_anatomy";
        }
        if (t.contains("脸") || t.contains("五官") || t.contains("不像") || t.contains("眼神") || t.contains("face")) {
            return "face_consistency";
        }
        if (t.contains("光") || t.contains("暗") || t.contains("曝光") || t.contains("色温") || t.contains("light")) {
            return "lighting";
        }
        if (t.contains("字") || t.contains("水印") || t.contains("logo") || t.contains("text")) {
            return "text_artifact";
        }
        if (t.contains("构图") || t.contains("机位") || t.contains("景别") || t.contains("比例")) {
            return "composition";
        }
        if (t.contains("画风") || t.contains("质感") || t.contains("漂移") || t.contains("风格")) {
            return "style_drift";
        }
        return "other";
    }

    /**
     * 根据文本内容启发式推断创作阶段
     *
     * @param code     编码
     * @param content  正文
     * @param fallback 兜底值
     * @return 阶段编码
     */
    private static String inferStageFromText(String code, String content, String fallback) {
        String hay = (code + " " + content).toLowerCase(Locale.ROOT);
        if (hay.contains("定妆") || hay.contains("三视图") || hay.contains("casting")) {
            return "casting";
        }
        if (hay.contains("分镜") || hay.contains("拆镜") || hay.contains("storyboard") || hay.contains("关键帧")) {
            return "storyboard";
        }
        if (hay.contains("运镜") || hay.contains("图生视频") || hay.contains("kling") || hay.contains("video")) {
            return "video";
        }
        if (hay.contains("封面") || hay.contains("海报") || hay.contains("cover")) {
            return "cover";
        }
        if (hay.contains("防吃书") || hay.contains("评审") || hay.contains("一致性") || hay.contains("review")) {
            return "review";
        }
        if (hay.contains("记忆") || hay.contains("伏笔") || hay.contains("memory")) {
            return "memory";
        }
        if (hay.contains("续写") || hay.contains("润色") || hay.contains("小说") || hay.contains("writing")) {
            return "writing";
        }
        return fallback;
    }

    /**
     * 根据正文启发式推断适配画风
     *
     * @param content  正文
     * @param fallback 兜底值
     * @return 画风编码
     */
    private static String inferStyleFromText(String content, String fallback) {
        String hay = content.toLowerCase(Locale.ROOT);
        if (hay.contains("古风") || hay.contains("仙侠") || hay.contains("汉服") || hay.contains("水墨")) {
            return "cinematic_ancient";
        }
        if (hay.contains("赛博") || hay.contains("霓虹") || hay.contains("悬疑") || hay.contains("雨夜")) {
            return "cyber_noir";
        }
        if (hay.contains("国漫") || hay.contains("二次元") || hay.contains("动漫") || hay.contains("anime")) {
            return "anime";
        }
        if (hay.contains("都市") || hay.contains("职场") || hay.contains("现代")) {
            return "modern_urban";
        }
        if (hay.contains("真人") || hay.contains("胶片") || hay.contains("写实")) {
            return "realistic";
        }
        return fallback;
    }

    /**
     * 根据编码与正文启发式推断适配模型家族
     *
     * @param code     编码
     * @param content  正文
     * @param fallback 兜底值
     * @return 模型家族编码
     */
    private static String inferModelFromText(String code, String content, String fallback) {
        String hay = (code + " " + content).toLowerCase(Locale.ROOT);
        if (hay.contains("kling") || hay.contains("可灵")) {
            return "kling";
        }
        if (hay.contains("seedance") || hay.contains("即梦")) {
            return "seedance";
        }
        if (hay.contains("flux")) {
            return "flux";
        }
        if (hay.contains("画幅") || hay.contains("构图") || hay.contains("光影") || hay.contains("image")) {
            return "gemini_image";
        }
        return fallback;
    }

    /**
     * 校验并返回合法的 {@code scribe.*} 提示词编码
     *
     * @param promptCode 原始编码
     * @return 规范化编码
     */
    private static String requireScribeCode(String promptCode) {
        if (!StringUtils.hasText(promptCode)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "promptCode 不能为空");
        }
        String code = promptCode.trim();
        if (!code.startsWith(ScribePromptServiceImpl.SCRIBE_PREFIX) || code.length() > 64) {
            throw new BizException(HttpStatus.BAD_REQUEST, "写作台提示词编码必须以 scribe. 开头且不超过 64 字符");
        }
        return code;
    }

    /**
     * 校验枚举字段合法性，不合法时返回默认值
     *
     * @param raw      输入值
     * @param allowed  合法集合
     * @param fallback 默认值
     * @return 合法枚举编码
     */
    private static String validateEnum(String raw, Set<String> allowed, String fallback) {
        if (!StringUtils.hasText(raw)) {
            return fallback;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return allowed.contains(normalized) ? normalized : fallback;
    }

    /**
     * 解析 AI 返回文本中的 JSON 对象（自动剥离 Markdown 代码块围栏）
     *
     * @param rawText 原始回复文本
     * @return JsonNode 或 null
     */
    private static JsonNode parseJsonObject(String rawText) {
        if (!StringUtils.hasText(rawText)) {
            return null;
        }
        String cleaned = rawText.trim();
        if (cleaned.startsWith("```")) {
            int firstNl = cleaned.indexOf('\n');
            if (firstNl > 0) {
                cleaned = cleaned.substring(firstNl + 1);
            }
            if (cleaned.endsWith("```")) {
                cleaned = cleaned.substring(0, cleaned.length() - 3);
            }
            cleaned = cleaned.trim();
        }
        int start = cleaned.indexOf('{');
        int end = cleaned.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            return JSON.readTree(cleaned.substring(start, end + 1));
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 读取 JSON 数组中的字符串列表
     *
     * @param node 数组节点
     * @return 字符串列表
     */
    private static List<String> readStringList(JsonNode node) {
        if (node == null || !node.isArray()) {
            return Collections.emptyList();
        }
        List<String> out = new ArrayList<>();
        for (JsonNode item : node) {
            String val = item.asString("").trim();
            if (StringUtils.hasText(val)) {
                out.add(val);
            }
        }
        return out;
    }

    /**
     * 清洗并去重标签数组（最多保留 8 个短标签）
     *
     * @param tags 原始标签列表
     * @return 清洗后的标签列表
     */
    private static List<String> cleanTags(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> set = new LinkedHashSet<>();
        for (String t : tags) {
            if (StringUtils.hasText(t)) {
                String clean = t.trim();
                if (clean.length() > 24) {
                    clean = clean.substring(0, 24);
                }
                set.add(clean);
                if (set.size() >= 8) {
                    break;
                }
            }
        }
        return new ArrayList<>(set);
    }

    /**
     * 解析标签 JSON 数组
     *
     * @param rawJson JSON 字符串
     * @return 标签列表
     */
    private List<String> parseTags(String rawJson) {
        if (!StringUtils.hasText(rawJson)) {
            return Collections.emptyList();
        }
        try {
            return JSON.readValue(rawJson, new TypeReference<List<String>>() {
            });
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    /**
     * 解析变量声明 JSON 数组
     *
     * @param rawJson JSON 字符串
     * @return 变量声明列表
     */
    private List<Map<String, Object>> parseVariables(String rawJson) {
        if (!StringUtils.hasText(rawJson)) {
            return Collections.emptyList();
        }
        try {
            return JSON.readValue(rawJson, new TypeReference<List<Map<String, Object>>>() {
            });
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    /**
     * 校验工坊条目是否命中关键词搜索
     *
     * @param vo 工坊条目
     * @param kw 小写关键词
     * @return 是否命中
     */
    private static boolean matchesKeyword(PromptWorkshopItemVO vo, String kw) {
        if (contains(vo.getPromptCode(), kw) || contains(vo.getName(), kw)
                || contains(vo.getRemark(), kw) || contains(vo.getContent(), kw)) {
            return true;
        }
        if (vo.getTags() != null) {
            for (String tag : vo.getTags()) {
                if (contains(tag, kw)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 判断文本是否包含小写关键词
     *
     * @param value 目标文本
     * @param kw    小写关键词
     * @return 是否包含
     */
    private static boolean contains(String value, String kw) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(kw);
    }

    /**
     * 规范化筛选项（{@code all} 或空视为不过滤）
     *
     * @param raw 筛选入参
     * @return 规范化值或空串
     */
    private static String normalizeFilter(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        return "all".equals(trimmed) ? "" : trimmed;
    }

    /**
     * 空值安全整数解包
     *
     * @param value 目标整数
     * @return 非负整数值
     */
    private static int safeInt(Integer value) {
        return value != null && value > 0 ? value : 0;
    }

    /**
     * 空值安全字符串提取
     *
     * @param value 目标对象
     * @return 字符串或空串
     */
    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    /**
     * 启发式规则优化内部结果载体
     * 1. 封装规则降级生成的增强提示词正文、负向排除词与变更摘要
     *
     * @param content        优化后正文
     * @param negativePrompt 优化后负向词
     * @param changeLog      变更日志
     * @date: 2026-12-27 23:32:00
     * @author xiangqian
     */
    private record HeuristicOptimizeResult(
            /**
             * 优化后的提示词正文
             */
            String content,
            /**
             * 优化后的负向排除词
             */
            String negativePrompt,
            /**
             * 变更日志
             */
            String changeLog
    ) {
    }
}
