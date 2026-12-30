package com.nebula.scribe.mcp.provider;

import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.CastingImagesBatchAddRequest;
import com.nebula.scribe.dto.EpisodeDistributionSaveRequest;
import com.nebula.scribe.dto.ImageGenerateRequest;
import com.nebula.scribe.dto.PromptFeedbackRequest;
import com.nebula.scribe.dto.PromptOptimizeRequest;
import com.nebula.scribe.dto.PromptWorkshopSaveRequest;
import com.nebula.scribe.dto.ShotCharacterBindingDTO;
import com.nebula.scribe.dto.ShotTakeDTO;
import com.nebula.scribe.mcp.service.ScribeMcpPlotService;
import com.nebula.scribe.mcp.spi.ScribeMcpInputSchema;
import com.nebula.scribe.mcp.spi.ScribeMcpScopes;
import com.nebula.scribe.mcp.spi.ScribeMcpToolArgs;
import com.nebula.scribe.mcp.spi.ScribeMcpToolContext;
import com.nebula.scribe.mcp.spi.ScribeMcpToolKind;
import com.nebula.scribe.mcp.spi.ScribeMcpToolProvider;
import com.nebula.scribe.mcp.spi.ScribeMcpToolSpec;
import com.nebula.scribe.service.ScribeCastingService;
import com.nebula.scribe.service.ScribeDistributionService;
import com.nebula.scribe.service.ScribeImageService;
import com.nebula.scribe.service.ScribePromptService;
import com.nebula.scribe.service.ScribePromptWorkshopService;
import com.nebula.scribe.service.ScribeStoryboardService;
import com.nebula.scribe.vo.CastingGroupVO;
import com.nebula.scribe.vo.CastingImageVO;
import com.nebula.scribe.vo.EpisodeDistributionVO;
import com.nebula.scribe.vo.ImageGenerateResultVO;
import com.nebula.scribe.vo.StoryboardEpisodeVO;
import com.nebula.scribe.vo.StoryboardShotVO;
import com.nebula.scribe.vo.WorkStyleBibleVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 公共提示词库与站内 AI 生图 MCP 工具提供者（意图级收敛版 · 5 工具）
 * 1. {@code get_prompt_templates} 与 {@code manage_prompt_template} 统一承接模板查询/渲染、生图能力探测、保存、反馈与 AI 优化
 * 2. 独立保留 {@code generate_casting_image}、{@code generate_storyboard_keyframe} 与 {@code generate_image}，边界清晰防误选
 *
 * @date: 2026-12-26 19:16:00
 * @author xiangqian
 */
@Component
public class ImagePromptMcpToolProvider implements ScribeMcpToolProvider {

    private final ScribePromptService promptService;
    private final ScribeImageService imageService;
    private final ScribeCastingService castingService;
    private final ScribeStoryboardService storyboardService;
    private final ScribeMcpPlotService plotService;
    private final ScribeDistributionService distributionService;
    private final ScribePromptWorkshopService workshopService;

    @Autowired
    public ImagePromptMcpToolProvider(ScribePromptService promptService,
                                      ScribeImageService imageService,
                                      ScribeCastingService castingService,
                                      ScribeStoryboardService storyboardService,
                                      ScribeMcpPlotService plotService,
                                      ScribeDistributionService distributionService,
                                      ScribePromptWorkshopService workshopService) {
        this.promptService = promptService;
        this.imageService = imageService;
        this.castingService = castingService;
        this.storyboardService = storyboardService;
        this.plotService = plotService;
        this.distributionService = distributionService;
        this.workshopService = workshopService;
    }

    public ImagePromptMcpToolProvider(ScribePromptService promptService,
                                      ScribeImageService imageService,
                                      ScribeCastingService castingService,
                                      ScribeStoryboardService storyboardService,
                                      ScribeMcpPlotService plotService,
                                      ScribeDistributionService distributionService) {
        this(promptService, imageService, castingService, storyboardService, plotService, distributionService, null);
    }

    @Override
    public String groupId() {
        return "image_prompt";
    }

    @Override
    public String groupName() {
        return "AI 提示词库与生图制作";
    }

    @Override
    public String groupDescription() {
        return "开放平台公共 ai_prompt 提示词模板读写渲染、反馈优化与站内 Rova 文生图/参考图图生图能力，直接入库到定妆组、分镜首帧或单集封面。";
    }

    @Override
    public int order() {
        return 55;
    }

    /**
     * 注册 5 个意图级提示词与 AI 生图 MCP 工具
     *
     * @param ctx MCP 公共上下文
     * @return 工具规范列表
     */
    @Override
    public List<ScribeMcpToolSpec> provide(ScribeMcpToolContext ctx) {
        ScribeMcpInputSchema variableDeclSchema = ScribeMcpInputSchema.object()
                .string("name", "变量名（对应模板中 {{变量名}}）")
                .string("type", "变量类型（默认 string）")
                .bool("required", "是否必填")
                .string("description", "变量中文说明")
                .required("name");

        return List.of(
                new ScribeMcpToolSpec(
                        "get_prompt_templates",
                        "查询/渲染提示词模板与站内生图能力",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "统一的提示词与生图能力只读查询工具："
                                + "1) 传 promptCode：读取单条共享 ai_prompt 模板详情，附带 variables 时自动渲染 {{变量名}} 占位符；"
                                + "2) 不传 promptCode：按 stage/style/modelFamily/prefix/keyword 列出平台全部 scribe.* 提示词模板；"
                                + "3) 传 includeCapability=true：附带当前站内 AI 生图服务在线状态、画幅映射与推荐出图流程。",
                        null,
                        ScribeMcpInputSchema.object()
                                .string("promptCode", "可选：指定提示词编码（传入则返回单条详情及渲染结果）")
                                .nestedObject("variables", "传 promptCode 时可选：变量键值映射，用于渲染 {{变量名}}",
                                        ScribeMcpInputSchema.object().allowAdditionalProperties())
                                .string("prefix", "列表模式可选：提示词编码前缀（如 scribe.video.policy.）")
                                .string("keyword", "列表模式可选：关键词筛选")
                                .oneOf("stage", "列表模式可选：创作阶段过滤", "all", "writing", "casting", "storyboard", "video", "review", "cover", "memory", "general")
                                .oneOf("style", "列表模式可选：适配画风过滤", "all", "general", "cinematic_ancient", "modern_urban", "cyber_noir", "anime", "realistic")
                                .oneOf("modelFamily", "列表模式可选：适配模型过滤", "all", "general", "llm", "gemini_image", "flux", "kling", "seedance")
                                .bool("includeCapability", "是否附带站内 AI 生图能力与推荐工作流信息，默认 false")
                                .build(),
                        this::handleGetPromptTemplates
                ),

                new ScribeMcpToolSpec(
                        "manage_prompt_template",
                        "保存提示词模板、记录反馈或 AI 优化候选版",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "统一的提示词工坊写入工具，按 action 执行："
                                + "1) save：新建或更新 scribe.* 模板（自动版本快照，支持 saveAsDraft=true 存草稿）；"
                                + "2) feedback：回写模板采纳（adopted）/淘汰（rejected）/缺陷（refine_issue）反馈；"
                                + "3) optimize：综合历史缺陷反馈由 AI 生成 vNext 待审草稿版（不覆盖线上生效版）。",
                        "仅允许读写 scribe.* 前缀编码；高频迭代建议先用 saveAsDraft=true。",
                        ScribeMcpInputSchema.object()
                                .oneOf("action", "操作类型", "save", "feedback", "optimize")
                                .string("promptCode", "目标提示词编码（必须以 scribe. 开头）")
                                .string("name", "save 可选：提示词中文名称")
                                .oneOf("role", "save 可选：消息角色", "system", "user", "assistant")
                                .string("content", "save 必填：提示词模板正文，支持 {{变量名}} 占位符")
                                .string("negativePrompt", "save 可选：默认负向排除词")
                                .arrayOfObjects("variables", "save 可选：变量声明数组", variableDeclSchema)
                                .string("remark", "save 可选：备注与适用场景说明")
                                .oneOf("stage", "save 可选：创作阶段分类", "writing", "casting", "storyboard", "video", "review", "cover", "memory", "general")
                                .oneOf("style", "save 可选：适配画风", "general", "cinematic_ancient", "modern_urban", "cyber_noir", "anime", "realistic")
                                .oneOf("modelFamily", "save 可选：适配模型", "general", "llm", "gemini_image", "flux", "kling", "seedance")
                                .strings("tags", "save 可选：分类标签列表")
                                .string("changeLog", "save 可选：本次版本变更说明")
                                .bool("saveAsDraft", "save 可选：是否存为待审候选草稿，默认 false")
                                .oneOf("feedbackType", "feedback 必填：反馈类型", "adopted", "rejected", "refine_issue", "manual_note")
                                .oneOf("issueTag", "feedback 可选：缺陷分类",
                                        "hands_anatomy", "face_consistency", "lighting", "composition", "text_artifact", "style_drift", "other")
                                .string("feedbackText", "feedback 可选：具体画面问题或优化建议")
                                .id("workId", "feedback 可选：关联作品ID")
                                .integer("versionNo", "feedback 可选：关联版本号", 1, 9999)
                                .string("goal", "optimize 可选：本次优化核心目标")
                                .string("extraGuidance", "optimize 可选：补充参考约束")
                                .bool("autoClassify", "optimize 可选：是否同步刷新分类标签，默认 true")
                                .required("action", "promptCode")
                                .build(),
                        this::handleManagePromptTemplate
                ),

                new ScribeMcpToolSpec(
                        "generate_casting_image",
                        "AI 生成定妆参考图并入库",
                        ScribeMcpToolKind.ADD,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "调用站内 Rova 生图服务生成角色/场景/道具参考图，并直接写入指定定妆图集组。传 referenceImageIds 可基于本组既有主图做图生图，确保同一张脸与服饰一致。",
                        "专用于定妆参考图；分镜首帧请用 generate_storyboard_keyframe，封面/通用配图请用 generate_image。单张约 30~50 秒，不回传 Base64。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("groupId", "目标定妆图集组ID")
                                .oneOf("role", "参考图视角", "front", "turnaround", "full_body", "profile",
                                        "expression", "action", "establishing", "lighting", "detail", "other")
                                .string("prompt", "完整正向生图提示词（建议先调 get_prompt_templates 与 get_work_bible）")
                                .string("negativePrompt", "可选负向排除词（留空自动继承该组或作品画风圣经负向词）")
                                .oneOf("aspectRatio", "目标画幅（留空继承该定妆组画幅）", "9:16", "16:9", "3:4", "1:1")
                                .string("size", "可选显式像素尺寸（如 1024x1792，优先于 aspectRatio）")
                                .ids("referenceImageIds", "可选本组已有参考图ID列表（最多3张），传入后走图生图保持人物/场景一致")
                                .string("label", "可选图片标题（如 正面特写定妆）")
                                .string("note", "可选用途备注")
                                .bool("isPrimary", "是否设为本组主参考图（Anchor）")
                                .required("workId", "groupId", "role", "prompt")
                                .build(),
                        this::handleGenerateCastingImage
                ),

                new ScribeMcpToolSpec(
                        "generate_storyboard_keyframe",
                        "AI 生成分镜首帧并写入 Takes",
                        ScribeMcpToolKind.ADD,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "调用站内 Rova 生图服务生成单镜首帧，默认自动提取本镜头已绑定角色与场景的定妆主参考图（最多3张）做图生图一致性生成，并直接追加到该镜头 Takes 池选定入片。若省略 prompt，自动读取该镜头已保存的 imagePrompt（绝不混用 videoPrompt）。",
                        "专用于分镜首帧；定妆图请用 generate_casting_image，封面/通用配图请用 generate_image。建议逐镜顺序调用避免上游限流。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("episodeId", "分镜集ID")
                                .id("shotId", "镜头ID")
                                .string("prompt", "可选：单镜正向生图提示词（留空时自动读取镜头 imagePrompt；传入时默认同步回写至 imagePrompt 且不影响 videoPrompt）")
                                .string("negativePrompt", "可选负向排除词（留空自动继承全剧画风圣经负向词）")
                                .oneOf("aspectRatio", "可选画幅（留空继承本分镜集画幅）", "9:16", "16:9", "3:4", "1:1")
                                .string("size", "可选显式像素尺寸")
                                .bool("useBoundReferences", "是否自动附带本镜已绑定角色/场景的定妆主参考图做图生图（默认 true）")
                                .bool("savePromptToShot", "传入 prompt 时是否同步回写到镜头 imagePrompt 字段（默认 true，不影响 videoPrompt）")
                                .string("label", "可选 Take 名称（留空自动命名）")
                                .string("note", "可选抽卡备注")
                                .bool("select", "是否将该版本设为当前选定入片（默认 true）")
                                .required("workId", "episodeId", "shotId")
                                .build(),
                        this::handleGenerateStoryboardKeyframe
                ),

                new ScribeMcpToolSpec(
                        "generate_image",
                        "通用 AI 生图 / 单集封面生成",
                        ScribeMcpToolKind.ADD,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "仅用于生成任意概念配图或短剧 9:16 单集竖版封面（同时传 workId、episodeId 与 saveAsEpisodeCover=true 时自动写入单集封面）。"
                                + "注意：生成角色/场景/道具定妆参考图请勿用此工具，请用 generate_casting_image；生成分镜首帧请用 generate_storyboard_keyframe。",
                        "默认不回传冗长 Base64，仅当 includeDataUri=true 时才返回完整 DataURI。",
                        ScribeMcpInputSchema.object()
                                .string("prompt", "完整正向生图提示词")
                                .string("negativePrompt", "可选负向排除词")
                                .oneOf("aspectRatio", "目标画幅", "9:16", "16:9", "3:4", "1:1")
                                .string("size", "可选显式像素尺寸")
                                .strings("referenceImages", "可选参考图 URL 或 DataURI（最多3张）")
                                .id("workId", "可选作品ID（配合 saveAsEpisodeCover 使用）")
                                .id("episodeId", "可选分镜集ID（配合 saveAsEpisodeCover 使用）")
                                .bool("saveAsEpisodeCover", "是否直接保存为该集 9:16 竖版封面（需同时传 workId 与 episodeId）")
                                .string("coverTitle", "可选封面主标题花字文案")
                                .bool("includeDataUri", "是否在返回体中包含完整 Base64 DataURI（默认 false）")
                                .required("prompt")
                                .build(),
                        this::handleGenerateImage
                )
        );
    }

    @SuppressWarnings("unchecked")
    private Object handleGetPromptTemplates(ScribeMcpToolArgs args) {
        String promptCode = args.string("promptCode");
        boolean includeCapability = args.bool("includeCapability", false);

        if (StringUtils.hasText(promptCode)) {
            Map<String, Object> vars = args.raw().get("variables") instanceof Map<?, ?> m
                    ? (Map<String, Object>) m
                    : null;
            Map<String, Object> detail = promptService.getAndRender(promptCode, vars);
            if (!includeCapability) {
                return detail;
            }
            Map<String, Object> combined = new LinkedHashMap<>(detail);
            combined.put("imageGenerationCapability", buildImageCapabilityInfo());
            return combined;
        }

        boolean hasWorkshopFilter = args.has("stage") || args.has("style") || args.has("modelFamily");
        Object templates = (workshopService != null && (hasWorkshopFilter || !args.has("prefix")))
                ? workshopService.listWorkshop(
                        args.string("stage"),
                        args.string("style"),
                        args.string("modelFamily"),
                        null,
                        args.string("keyword"))
                : promptService.listTemplates(args.string("prefix"), args.string("keyword"));

        if (!includeCapability) {
            return templates;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("imageGenerationCapability", buildImageCapabilityInfo());
        out.put("templates", templates);
        return out;
    }

    @SuppressWarnings("unchecked")
    private Object handleManagePromptTemplate(ScribeMcpToolArgs args) {
        String action = args.requiredString("action");
        String promptCode = args.requiredString("promptCode");
        return switch (action) {
            case "save" -> {
                List<Map<String, Object>> vars = args.raw().get("variables") instanceof List<?> list
                        ? (List<Map<String, Object>>) list
                        : null;
                if (workshopService != null) {
                    PromptWorkshopSaveRequest req = new PromptWorkshopSaveRequest();
                    req.setPromptCode(promptCode);
                    req.setName(args.string("name"));
                    req.setRole(args.string("role"));
                    req.setContent(args.requiredString("content"));
                    req.setNegativePrompt(args.string("negativePrompt"));
                    req.setVariables(vars);
                    req.setRemark(args.string("remark"));
                    req.setStage(args.string("stage"));
                    req.setStyle(args.string("style"));
                    req.setModelFamily(args.string("modelFamily"));
                    req.setTags(args.stringList("tags"));
                    req.setChangeLog(args.string("changeLog"));
                    req.setOrigin("mcp");
                    req.setSaveAsDraft(args.bool("saveAsDraft", false));
                    yield workshopService.save(req);
                }
                yield promptService.saveTemplate(
                        promptCode,
                        args.string("name"),
                        args.string("role"),
                        args.requiredString("content"),
                        vars,
                        args.string("remark"));
            }
            case "feedback" -> {
                if (workshopService == null) {
                    throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "提示词工坊服务未启用");
                }
                PromptFeedbackRequest req = new PromptFeedbackRequest();
                req.setFeedbackType(args.requiredString("feedbackType"));
                req.setIssueTag(args.string("issueTag"));
                req.setFeedbackText(args.string("feedbackText"));
                req.setWorkId(args.optionalId("workId"));
                req.setVersionNo(args.optionalInt("versionNo"));
                yield workshopService.recordFeedback(promptCode, req);
            }
            case "optimize" -> {
                if (workshopService == null) {
                    throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "提示词工坊服务未启用");
                }
                PromptOptimizeRequest req = new PromptOptimizeRequest();
                req.setGoal(args.string("goal"));
                req.setExtraGuidance(args.string("extraGuidance"));
                req.setAutoClassify(args.bool("autoClassify", true));
                yield workshopService.optimizeWithAi(promptCode, req);
            }
            default -> throw new IllegalArgumentException("不支持的 action: " + action + "，请传 save / feedback / optimize");
        };
    }

    private Map<String, Object> buildImageCapabilityInfo() {
        Map<String, Object> info = new LinkedHashMap<>(imageService.status());
        info.put("aspectRatioSizes", Map.of(
                "9:16", "1024x1792",
                "16:9", "1792x1024",
                "3:4", "896x1152",
                "1:1", "1024x1024"));
        info.put("maxReferenceImages", 3);
        info.put("recommendedPromptCodes", List.of(
                "scribe.image.casting.character",
                "scribe.image.casting.location",
                "scribe.image.casting.item",
                "scribe.image.storyboard.keyframe",
                "scribe.image.episode.cover"));
        info.put("recommendedWorkflow", List.of(
                "1. 调用 get_prompt_templates 读取公共 ai_prompt 提示词规范与变量说明",
                "2. 调用 get_work_bible / get_drama_context(episodeId=...) 获取全剧画风圣经、设定与分镜脚本",
                "3. 先用 generate_casting_image(role='front') 生成主角正脸锚点图，再带 referenceImageIds 生成三视图/全身/神态图保持一致",
                "4. 再用 generate_storyboard_keyframe(useBoundReferences=true) 自动附带定妆主图生成分镜首帧并写入 Takes 池"));
        return info;
    }

    private Map<String, Object> handleGenerateCastingImage(ScribeMcpToolArgs args) {
        Long workId = args.id("workId");
        Long groupId = args.id("groupId");
        String role = args.requiredString("role").trim();
        String prompt = args.requiredString("prompt").trim();

        List<CastingGroupVO> groups = castingService.listGroups(workId, null);
        CastingGroupVO targetGroup = groups.stream()
                .filter(g -> String.valueOf(groupId).equals(g.getId()))
                .findFirst()
                .orElseThrow(() -> new BizException(HttpStatus.NOT_FOUND, "定妆图集组不存在: " + groupId));

        WorkStyleBibleVO bible = castingService.getStyleBible(workId);
        String negative = args.string("negativePrompt");
        if (!StringUtils.hasText(negative)) {
            negative = StringUtils.hasText(targetGroup.getNegativePrompt())
                    ? targetGroup.getNegativePrompt()
                    : (bible != null ? bible.getNegativePrompt() : null);
        }

        List<String> refUrls = new ArrayList<>();
        List<Long> refIds = args.idList("referenceImageIds");
        if (refIds != null && !refIds.isEmpty() && targetGroup.getImages() != null) {
            for (Long refId : refIds) {
                if (refUrls.size() >= 3) {
                    break;
                }
                String refIdStr = String.valueOf(refId);
                targetGroup.getImages().stream()
                        .filter(img -> refIdStr.equals(img.getId()) && StringUtils.hasText(img.getUrl()))
                        .findFirst()
                        .ifPresent(img -> refUrls.add(img.getUrl()));
            }
        }

        ImageGenerateRequest genReq = new ImageGenerateRequest();
        genReq.setPrompt(prompt);
        genReq.setNegativePrompt(negative);
        genReq.setAspectRatio(StringUtils.hasText(args.string("aspectRatio"))
                ? args.string("aspectRatio")
                : targetGroup.getAspectRatio());
        genReq.setSize(args.string("size"));
        genReq.setReferenceImages(refUrls);

        ImageGenerateResultVO generated = imageService.generate(genReq);

        CastingImagesBatchAddRequest.CastingImageAddItem item = new CastingImagesBatchAddRequest.CastingImageAddItem();
        item.setUrl(generated.getUrl());
        item.setRole(role);
        item.setLabel(StringUtils.hasText(args.string("label")) ? args.string("label").trim() : ("AI " + role));
        String costHint = generated.getCostMs() != null ? String.format("%.1fs", generated.getCostMs() / 1000.0) : "";
        String defaultNote = "MCP/Codex AI " + ("i2i".equals(generated.getMode()) ? "参考图生图" : "文生图")
                + (costHint.isEmpty() ? "" : " · " + costHint);
        item.setNote(StringUtils.hasText(args.string("note")) ? args.string("note").trim() : defaultNote);
        item.setIsPrimary(args.optionalBool("isPrimary"));
        item.setFileName("mcp-" + role + ".png");
        item.setWidth(generated.getWidth());
        item.setHeight(generated.getHeight());

        CastingImagesBatchAddRequest batchReq = new CastingImagesBatchAddRequest();
        batchReq.setItems(List.of(item));
        CastingGroupVO updated = castingService.addImages(workId, groupId, batchReq);

        CastingImageVO latest = (updated.getImages() != null && !updated.getImages().isEmpty())
                ? updated.getImages().get(updated.getImages().size() - 1)
                : null;

        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("workId", String.valueOf(workId));
        receipt.put("groupId", updated.getId());
        receipt.put("groupName", updated.getName());
        receipt.put("imageId", latest != null ? latest.getId() : null);
        receipt.put("role", role);
        receipt.put("mode", generated.getMode());
        receipt.put("referenceCountUsed", refUrls.size());
        receipt.put("width", generated.getWidth());
        receipt.put("height", generated.getHeight());
        receipt.put("size", generated.getSize());
        receipt.put("provider", generated.getProvider());
        receipt.put("costMs", generated.getCostMs());
        receipt.put("totalImagesInGroup", updated.getImages() != null ? updated.getImages().size() : 0);
        return receipt;
    }

    private Map<String, Object> handleGenerateStoryboardKeyframe(ScribeMcpToolArgs args) {
        Long workId = args.id("workId");
        Long episodeId = args.id("episodeId");
        Long shotId = args.id("shotId");
        String explicitPrompt = args.string("prompt");
        boolean useBoundRefs = args.bool("useBoundReferences", true);
        boolean savePromptToShot = args.bool("savePromptToShot", true);
        boolean select = args.bool("select", true);

        List<StoryboardEpisodeVO> episodes = storyboardService.listEpisodes(workId);
        StoryboardEpisodeVO targetEp = episodes.stream()
                .filter(ep -> String.valueOf(episodeId).equals(ep.getId()))
                .findFirst()
                .orElseThrow(() -> new BizException(HttpStatus.NOT_FOUND, "分镜集不存在: " + episodeId));

        StoryboardShotVO targetShot = targetEp.getShots().stream()
                .filter(s -> String.valueOf(shotId).equals(s.getId()))
                .findFirst()
                .orElseThrow(() -> new BizException(HttpStatus.NOT_FOUND, "指定分镜集下未找到镜头ID: " + shotId));

        String prompt = StringUtils.hasText(explicitPrompt)
                ? explicitPrompt.trim()
                : (StringUtils.hasText(targetShot.getImagePrompt()) ? targetShot.getImagePrompt().trim() : null);
        if (!StringUtils.hasText(prompt)) {
            throw new BizException(HttpStatus.BAD_REQUEST,
                    "未提供 prompt 且该镜头尚未配置 imagePrompt，请先传入 prompt 或调用 save_episode(episodeId, shotId, imagePrompt) 写入首帧生图提示词");
        }

        WorkStyleBibleVO bible = castingService.getStyleBible(workId);
        String negative = args.string("negativePrompt");
        if (!StringUtils.hasText(negative) && bible != null) {
            negative = bible.getNegativePrompt();
        }

        List<String> refUrls = useBoundRefs ? collectBoundShotReferences(workId, targetShot) : List.of();

        ImageGenerateRequest genReq = new ImageGenerateRequest();
        genReq.setPrompt(prompt);
        genReq.setNegativePrompt(negative);
        genReq.setAspectRatio(StringUtils.hasText(args.string("aspectRatio"))
                ? args.string("aspectRatio")
                : targetEp.getAspectRatio());
        genReq.setSize(args.string("size"));
        genReq.setReferenceImages(refUrls);

        ImageGenerateResultVO generated = imageService.generate(genReq);

        ShotTakeDTO take = new ShotTakeDTO();
        take.setKind("keyframe");
        take.setImageUrl(generated.getUrl());
        take.setLabel(StringUtils.hasText(args.string("label")) ? args.string("label").trim() : "AI 首帧 (MCP)");
        take.setModel(StringUtils.hasText(generated.getModel())
                ? generated.getProvider() + "/" + generated.getModel()
                : generated.getProvider() + " (" + generated.getMode() + ")");
        take.setNote(args.string("note"));

        StoryboardShotVO updatedShot = plotService.appendShotTake(workId, episodeId, shotId, take, select, null);
        if (StringUtils.hasText(explicitPrompt) && savePromptToShot) {
            StoryboardShotVO promptUpdated = plotService.updateShotPrompts(workId, episodeId, shotId, prompt, null, null);
            if (promptUpdated != null) {
                updatedShot = promptUpdated;
            }
        }
        ShotTakeDTO latestTake = (updatedShot.getTakes() != null && !updatedShot.getTakes().isEmpty())
                ? updatedShot.getTakes().get(updatedShot.getTakes().size() - 1)
                : null;

        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("workId", String.valueOf(workId));
        receipt.put("episodeId", targetEp.getId());
        receipt.put("shotId", updatedShot.getId());
        receipt.put("takeId", latestTake != null ? latestTake.getId() : null);
        receipt.put("shotStatus", updatedShot.getStatus());
        receipt.put("mode", generated.getMode());
        receipt.put("referenceCountUsed", refUrls.size());
        receipt.put("width", generated.getWidth());
        receipt.put("height", generated.getHeight());
        receipt.put("size", generated.getSize());
        receipt.put("provider", generated.getProvider());
        receipt.put("costMs", generated.getCostMs());
        receipt.put("totalTakesInShot", updatedShot.getTakes() != null ? updatedShot.getTakes().size() : 0);
        return receipt;
    }

    private Map<String, Object> handleGenerateImage(ScribeMcpToolArgs args) {
        ImageGenerateRequest genReq = new ImageGenerateRequest();
        genReq.setPrompt(args.requiredString("prompt").trim());
        genReq.setNegativePrompt(args.string("negativePrompt"));
        genReq.setAspectRatio(args.string("aspectRatio"));
        genReq.setSize(args.string("size"));
        genReq.setReferenceImages(args.stringList("referenceImages"));

        ImageGenerateResultVO generated = imageService.generate(genReq);

        boolean saveCover = args.bool("saveAsEpisodeCover", false);
        EpisodeDistributionVO savedDist = null;
        if (saveCover) {
            Long workId = args.id("workId");
            Long episodeId = args.id("episodeId");
            EpisodeDistributionVO existing = distributionService.listEpisodeDistributions(workId).stream()
                    .filter(ep -> String.valueOf(episodeId).equals(ep.getEpisodeId()))
                    .findFirst()
                    .orElse(null);
            EpisodeDistributionSaveRequest distReq = new EpisodeDistributionSaveRequest();
            distReq.setStage(existing != null && StringUtils.hasText(existing.getStage())
                    ? existing.getStage()
                    : "storyboarding");
            distReq.setAccessType(existing != null && StringUtils.hasText(existing.getAccessType())
                    ? existing.getAccessType()
                    : "free");
            distReq.setPlannedReleaseDate(existing != null ? existing.getPlannedReleaseDate() : null);
            distReq.setProducerNote(existing != null ? existing.getProducerNote() : null);
            distReq.setReleases(existing != null && existing.getReleases() != null
                    ? existing.getReleases()
                    : List.of());
            distReq.setCoverUrl(generated.getUrl());
            if (StringUtils.hasText(args.string("coverTitle"))) {
                distReq.setCoverTitle(args.string("coverTitle").trim());
            } else if (existing != null) {
                distReq.setCoverTitle(existing.getCoverTitle());
            }
            savedDist = distributionService.saveEpisodeDistribution(workId, episodeId, distReq);
        }

        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("mode", generated.getMode());
        receipt.put("provider", generated.getProvider());
        receipt.put("width", generated.getWidth());
        receipt.put("height", generated.getHeight());
        receipt.put("size", generated.getSize());
        receipt.put("mimeType", generated.getMimeType());
        receipt.put("costMs", generated.getCostMs());
        receipt.put("savedAsEpisodeCover", savedDist != null);
        if (savedDist != null) {
            receipt.put("episodeId", savedDist.getEpisodeId());
        }
        if (args.bool("includeDataUri", false)) {
            receipt.put("url", generated.getUrl());
        }
        return receipt;
    }

    private List<String> collectBoundShotReferences(Long workId, StoryboardShotVO shot) {
        List<CastingGroupVO> allGroups = castingService.listGroups(workId, null);
        if (allGroups == null || allGroups.isEmpty()) {
            return List.of();
        }
        List<String> urls = new ArrayList<>();
        if (shot.getCharacterBindings() != null) {
            for (ShotCharacterBindingDTO b : shot.getCharacterBindings()) {
                if (urls.size() >= 3 || b == null) {
                    break;
                }
                String url = findPrimaryImageUrl(allGroups, b.getCharacterId(), b.getGroupId());
                if (StringUtils.hasText(url) && !urls.contains(url)) {
                    urls.add(url);
                }
            }
        }
        if (urls.size() < 3 && (shot.getLocationId() != null || StringUtils.hasText(shot.getLocationGroupId()))) {
            String url = findPrimaryImageUrl(allGroups, shot.getLocationId(), shot.getLocationGroupId());
            if (StringUtils.hasText(url) && !urls.contains(url)) {
                urls.add(url);
            }
        }
        return urls;
    }

    private static String findPrimaryImageUrl(List<CastingGroupVO> groups, Long assetId, String groupId) {
        CastingGroupVO target = null;
        if (StringUtils.hasText(groupId)) {
            target = groups.stream()
                    .filter(g -> groupId.equals(g.getId()))
                    .findFirst()
                    .orElse(null);
        }
        if (target == null && assetId != null) {
            target = groups.stream()
                    .filter(g -> Objects.equals(assetId, g.getCharacterId())
                            && g.getImages() != null && !g.getImages().isEmpty())
                    .sorted((a, b) -> Boolean.compare(Boolean.TRUE.equals(b.getIsDefault()),
                            Boolean.TRUE.equals(a.getIsDefault())))
                    .findFirst()
                    .orElse(null);
        }
        if (target == null || target.getImages() == null || target.getImages().isEmpty()) {
            return null;
        }
        List<CastingImageVO> images = target.getImages();
        return images.stream()
                .filter(img -> Boolean.TRUE.equals(img.getIsPrimary()) && StringUtils.hasText(img.getUrl()))
                .map(CastingImageVO::getUrl)
                .findFirst()
                .orElseGet(() -> images.stream()
                        .map(CastingImageVO::getUrl)
                        .filter(StringUtils::hasText)
                        .findFirst()
                        .orElse(null));
    }
}
