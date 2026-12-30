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
 * 公共提示词库与站内 AI 生图 MCP 工具提供者
 * 1. 向 Codex 等外部大模型暴露平台共享 {@code ai_prompt} 与提示词工坊多维分类、版本快照、反馈归因及 AI 优化能力
 * 2. 暴露站内 Rova 文生图与参考图图生图能力，并支持一键生成后直接落库至视觉定妆图集组、短剧分镜 Takes 池或单集竖版封面
 *
 * @date: 2026-12-26 19:16:00
 * @author xiangqian
 */
@Component
public class ImagePromptMcpToolProvider implements ScribeMcpToolProvider {

    /**
     * 公共提示词模板服务（读写共享表 ai_prompt）
     */
    private final ScribePromptService promptService;

    /**
     * 站内 AI 生图服务（Rova OpenAI 兼容 /images/generations & /images/edits）
     */
    private final ScribeImageService imageService;

    /**
     * 视觉定妆服务（查询已有定妆参考图并落库新生成参考图）
     */
    private final ScribeCastingService castingService;

    /**
     * 分镜台服务（读取分镜与绑定角色/场景资产）
     */
    private final ScribeStoryboardService storyboardService;

    /**
     * 复合回写服务（将生成首帧追加到单镜 Takes 池）
     */
    private final ScribeMcpPlotService plotService;

    /**
     * 发行服务（支持直接保存单集竖版封面）
     */
    private final ScribeDistributionService distributionService;

    /**
     * 提示词工坊服务（多维分类、版本快照、反馈与 AI 优化）
     */
    private final ScribePromptWorkshopService workshopService;

    /**
     * 构造提示词与生图 MCP 工具提供者（Spring 自动装配入口）
     *
     * @param promptService       公共提示词模板服务
     * @param imageService        站内生图服务
     * @param castingService      视觉定妆服务
     * @param storyboardService   分镜台服务
     * @param plotService         复合回写服务
     * @param distributionService 发行服务
     * @param workshopService     提示词工坊服务
     */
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

    /**
     * 兼容构造器（供不依赖工坊服务的既有单元测试直接实例化）
     *
     * @param promptService       公共提示词模板服务
     * @param imageService        站内生图服务
     * @param castingService      视觉定妆服务
     * @param storyboardService   分镜台服务
     * @param plotService         复合回写服务
     * @param distributionService 发行服务
     */
    public ImagePromptMcpToolProvider(ScribePromptService promptService,
                                      ScribeImageService imageService,
                                      ScribeCastingService castingService,
                                      ScribeStoryboardService storyboardService,
                                      ScribeMcpPlotService plotService,
                                      ScribeDistributionService distributionService) {
        this(promptService, imageService, castingService, storyboardService, plotService, distributionService, null);
    }

    /**
     * 返回分组唯一标识
     *
     * @return 分组标识
     */
    @Override
    public String groupId() {
        return "image_prompt";
    }

    /**
     * 返回分组展示名称
     *
     * @return 分组名称
     */
    @Override
    public String groupName() {
        return "AI 提示词库与生图制作";
    }

    /**
     * 返回分组说明
     *
     * @return 分组描述
     */
    @Override
    public String groupDescription() {
        return "开放平台公共 ai_prompt 提示词模板读写渲染与站内 Rova 文生图/参考图图生图能力，让 Codex 先按模板撰写高精提示词，再直接出图并入库到定妆组、分镜首帧或单集封面。";
    }

    /**
     * 返回分组排序优先级
     *
     * @return 排序值
     */
    @Override
    public int order() {
        return 55;
    }

    /**
     * 注册 7 个提示词与 AI 生图相关 MCP 工具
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
                // 1. 查询生图能力与推荐工作流
                new ScribeMcpToolSpec(
                        "get_image_generation_capability",
                        "查询站内 AI 生图能力与规范",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "告诉 Codex / AI 客户端本平台已内置 AI 生图服务（支持文生图与参考图图生图），返回当前在线状态、画幅映射与推荐出图工作流。",
                        null,
                        ScribeMcpInputSchema.object().build(),
                        args -> buildImageCapabilityInfo()
                ),

                // 2. 列出数据库公共提示词模板（支持按阶段/画风/模型多维过滤）
                new ScribeMcpToolSpec(
                        "list_prompt_templates",
                        "列出公共 AI 提示词模板（支持多维分类筛选）",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "查询平台共享 ai_prompt 与提示词工坊中的全部 scribe.* 提示词模板（含创作阶段、适配画风、适配模型、版本号与采纳率健康度），便于 Codex 按场景精准选用提示词。",
                        null,
                        ScribeMcpInputSchema.object()
                                .string("prefix", "可选提示词编码前缀（默认 scribe.）")
                                .string("keyword", "可选关键词筛选（匹配编码、名称、标签、说明或正文）")
                                .oneOf("stage", "可选创作阶段过滤", "all", "writing", "casting", "storyboard", "video", "review", "cover", "memory", "general")
                                .oneOf("style", "可选适配画风过滤", "all", "general", "cinematic_ancient", "modern_urban", "cyber_noir", "anime", "realistic")
                                .oneOf("modelFamily", "可选适配模型过滤", "all", "general", "llm", "gemini_image", "flux", "kling", "seedance")
                                .build(),
                        args -> {
                            boolean hasWorkshopFilter = args.has("stage") || args.has("style") || args.has("modelFamily");
                            if (workshopService != null && (hasWorkshopFilter || !args.has("prefix"))) {
                                return workshopService.listWorkshop(
                                        args.string("stage"),
                                        args.string("style"),
                                        args.string("modelFamily"),
                                        null,
                                        args.string("keyword"));
                            }
                            return promptService.listTemplates(args.string("prefix"), args.string("keyword"));
                        }
                ),

                // 3. 获取并可选渲染单个提示词模板
                new ScribeMcpToolSpec(
                        "get_prompt_template",
                        "获取并渲染指定提示词模板",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "按 promptCode 读取共享 ai_prompt 模板详情；传入 variables 对象时自动用 {{变量名}} 引擎渲染出可直接用于生图或写作的完整提示词。",
                        null,
                        ScribeMcpInputSchema.object()
                                .string("promptCode", "提示词编码（如 scribe.image.casting.character、scribe.image.storyboard.keyframe）")
                                .nestedObject("variables", "可选变量键值映射，用于直接渲染 {{变量名}} 占位符",
                                        ScribeMcpInputSchema.object().allowAdditionalProperties())
                                .required("promptCode")
                                .build(),
                        args -> {
                            @SuppressWarnings("unchecked")
                            Map<String, Object> vars = args.raw().get("variables") instanceof Map<?, ?> m
                                    ? (Map<String, Object>) m
                                    : null;
                            return promptService.getAndRender(args.requiredString("promptCode"), vars);
                        }
                ),

                // 4. 保存/更新写作台提示词模板（自动创建版本快照并支持分类与草稿模式）
                new ScribeMcpToolSpec(
                        "save_prompt_template",
                        "保存提示词模板到工坊与公共库（自动版本快照）",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "新建或更新一条 scribe.* 提示词模板写入平台共享 ai_prompt 与提示词工坊，自动创建递增版本快照并支持分类标签与 saveAsDraft=true 草稿模式。",
                        "仅允许读写 scribe.* 前缀的提示词编码；建议高频迭代时先传 saveAsDraft=true 供人工对比确认后再发布。",
                        ScribeMcpInputSchema.object()
                                .string("promptCode", "提示词编码（必须以 scribe. 开头，如 scribe.image.casting.guofeng）")
                                .string("name", "提示词中文名称")
                                .oneOf("role", "消息角色", "system", "user", "assistant")
                                .string("content", "提示词模板正文，支持 {{变量名}} 占位符")
                                .string("negativePrompt", "可选默认负向排除词（生图/视频场景）")
                                .arrayOfObjects("variables", "可选变量声明数组（供后台提示词编辑器渲染）", variableDeclSchema)
                                .string("remark", "备注与适用场景说明")
                                .oneOf("stage", "可选创作阶段分类", "writing", "casting", "storyboard", "video", "review", "cover", "memory", "general")
                                .oneOf("style", "可选适配画风", "general", "cinematic_ancient", "modern_urban", "cyber_noir", "anime", "realistic")
                                .oneOf("modelFamily", "可选适配模型", "general", "llm", "gemini_image", "flux", "kling", "seedance")
                                .strings("tags", "可选分类标签列表")
                                .string("changeLog", "可选本次版本变更说明")
                                .bool("saveAsDraft", "是否存为待审候选草稿（true 时不覆盖线上生效版），默认 false")
                                .required("promptCode", "content")
                                .build(),
                        args -> {
                            @SuppressWarnings("unchecked")
                            List<Map<String, Object>> vars = args.raw().get("variables") instanceof List<?> list
                                    ? (List<Map<String, Object>>) list
                                    : null;
                            if (workshopService != null) {
                                PromptWorkshopSaveRequest req = new PromptWorkshopSaveRequest();
                                req.setPromptCode(args.requiredString("promptCode"));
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
                                return workshopService.save(req);
                            }
                            return promptService.saveTemplate(
                                    args.requiredString("promptCode"),
                                    args.string("name"),
                                    args.string("role"),
                                    args.requiredString("content"),
                                    vars,
                                    args.string("remark"));
                        }
                ),

                // 4b. 回写提示词效果反馈（采纳/淘汰/精修缺陷归因）
                new ScribeMcpToolSpec(
                        "record_prompt_feedback",
                        "回写提示词出图效果与缺陷反馈",
                        ScribeMcpToolKind.ADD,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "在多模态审图（includePreview=true）或主图选定后，记录指定提示词模板的采纳（adopted）、淘汰（rejected）或画面缺陷反馈（refine_issue），驱动提示词采纳率看板与 AI 持续优化。",
                        "沉淀的数据可在前台「提示词工坊」查看，并作为 optimize_prompt_template 自动生成优化版的核心依据。",
                        ScribeMcpInputSchema.object()
                                .string("promptCode", "目标提示词编码（如 scribe.image.storyboard.keyframe）")
                                .oneOf("feedbackType", "反馈类型", "adopted", "rejected", "refine_issue", "manual_note")
                                .oneOf("issueTag", "可选缺陷分类（未传时根据 feedbackText 自动推断）",
                                        "hands_anatomy", "face_consistency", "lighting", "composition", "text_artifact", "style_drift", "other")
                                .string("feedbackText", "具体画面问题或优化建议（如「人物左手出现6根手指，背景略微过曝」）")
                                .id("workId", "可选关联作品ID")
                                .integer("versionNo", "可选关联版本号", 1, 9999)
                                .required("promptCode", "feedbackType")
                                .build(),
                        args -> {
                            if (workshopService == null) {
                                throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "提示词工坊服务未启用");
                            }
                            PromptFeedbackRequest req = new PromptFeedbackRequest();
                            req.setFeedbackType(args.requiredString("feedbackType"));
                            req.setIssueTag(args.string("issueTag"));
                            req.setFeedbackText(args.string("feedbackText"));
                            req.setWorkId(args.optionalId("workId"));
                            req.setVersionNo(args.optionalInt("versionNo"));
                            return workshopService.recordFeedback(args.requiredString("promptCode"), req);
                        }
                ),

                // 4c. AI 诊断历史反馈并生成 vNext 优化草稿版
                new ScribeMcpToolSpec(
                        "optimize_prompt_template",
                        "AI 基于反馈生成提示词优化候选版（vNext 草稿）",
                        ScribeMcpToolKind.ADD,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "综合指定提示词当前正文与最近精修缺陷反馈样本，调用 AI 生成一条新的 draft 候选优化版本（完整保留 {{变量}} 占位符），不静默覆盖线上生效版，供人工在前台对比发布。",
                        "始终生成为 draft 待审草稿，确保线上生产安全。",
                        ScribeMcpInputSchema.object()
                                .string("promptCode", "目标提示词编码")
                                .string("goal", "本次优化核心目标（如「修复多手指问题并增强古风电影光影层次」）")
                                .string("extraGuidance", "可选补充参考约束")
                                .bool("autoClassify", "是否同步刷新分类标签，默认 true")
                                .required("promptCode")
                                .build(),
                        args -> {
                            if (workshopService == null) {
                                throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "提示词工坊服务未启用");
                            }
                            PromptOptimizeRequest req = new PromptOptimizeRequest();
                            req.setGoal(args.string("goal"));
                            req.setExtraGuidance(args.string("extraGuidance"));
                            req.setAutoClassify(args.bool("autoClassify", true));
                            return workshopService.optimizeWithAi(args.requiredString("promptCode"), req);
                        }
                ),

                // 5. 生成视觉定妆参考图并直接入库定妆组
                new ScribeMcpToolSpec(
                        "generate_casting_image",
                        "AI 生成定妆参考图并入库",
                        ScribeMcpToolKind.ADD,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "调用站内 Rova 生图服务生成角色/场景/道具参考图，并直接写入指定定妆图集组。传 referenceImageIds 可基于本组既有主图做图生图，确保同一张脸与服饰一致。",
                        "单张生图约耗时 30~50 秒；为避免撑爆上下文，返回值仅包含入库 ID、尺寸与耗时，不回传完整 Base64 图像正文。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("groupId", "目标定妆图集组ID")
                                .oneOf("role", "参考图视角", "front", "turnaround", "full_body", "profile",
                                        "expression", "action", "establishing", "lighting", "detail", "other")
                                .string("prompt", "完整正向生图提示词（建议先读 list_prompt_templates 与 get_work_bible 后由 Codex 精写）")
                                .string("negativePrompt", "可选负向排除词（留空自动继承该组或作品画风圣经负向词）")
                                .oneOf("aspectRatio", "目标画幅（留空继承该定妆组画幅）", "9:16", "16:9", "3:4", "1:1")
                                .string("size", "可选显式像素尺寸（如 1024x1792，优先于 aspectRatio）")
                                .ids("referenceImageIds", "可选本组已有参考图ID列表（最多3张），传入后走图生图编辑接口保持人物/场景一致")
                                .string("label", "可选图片标题（如 正面特写定妆）")
                                .string("note", "可选用途备注")
                                .bool("isPrimary", "是否设为本组主参考图（Anchor）")
                                .required("workId", "groupId", "role", "prompt")
                                .build(),
                        this::handleGenerateCastingImage
                ),

                // 6. 生成短剧分镜首帧并自动写入 Takes 抽卡池
                new ScribeMcpToolSpec(
                        "generate_storyboard_keyframe",
                        "AI 生成分镜首帧并写入 Takes",
                        ScribeMcpToolKind.ADD,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "调用站内 Rova 生图服务生成单镜首帧，默认自动提取本镜头已绑定角色与场景的定妆主参考图（最多3张）做图生图一致性生成，并直接追加到该镜头 Takes 池选定入片。若省略 prompt，自动读取该镜头已保存的 imagePrompt（首帧生图提示词，绝不混用 videoPrompt）。",
                        "单张生图约耗时 30~50 秒；返回紧缩回执（含 takeId、参考图数量、尺寸与耗时），不回传完整 Base64。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("episodeId", "分镜集ID")
                                .id("shotId", "镜头ID")
                                .string("prompt", "可选：单镜正向生图提示词（留空时自动读取镜头 imagePrompt；传入时默认同步回写至镜头 imagePrompt 且不影响 videoPrompt）")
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

                // 7. 通用生图（支持顺手设为单集竖版封面）
                new ScribeMcpToolSpec(
                        "generate_image",
                        "通用 AI 生图 / 单集封面生成",
                        ScribeMcpToolKind.ADD,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "调用站内 Rova 生图服务生成任意概念图或短剧 9:16 单集竖版封面；当同时传入 workId、episodeId 且 saveAsEpisodeCover=true 时自动写入单集发行封面。",
                        "默认不回传冗长 Base64（避免塞满对话上下文），仅当 includeDataUri=true 时才返回完整 DataURI。",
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
                                .bool("includeDataUri", "是否在返回体中包含完整 Base64 DataURI（默认 false，建议保持 false）")
                                .required("prompt")
                                .build(),
                        this::handleGenerateImage
                )
        );
    }

    /**
     * 组装当前站内生图能力说明与 Codex 推荐调用步骤
     *
     * @return 能力元数据 Map
     */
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
                "1. 调用 list_prompt_templates / get_prompt_template 读取公共 ai_prompt 提示词规范与变量说明",
                "2. 调用 get_work_bible / get_episode_pack 获取全剧画风圣经、设定与分镜脚本",
                "3. 先用 generate_casting_image(role='front') 生成主角正脸锚点图，再带 referenceImageIds 生成三视图/全身/神态图保持一致",
                "4. 再用 generate_storyboard_keyframe(useBoundReferences=true) 自动附带定妆主图生成分镜首帧并写入 Takes 池"));
        return info;
    }

    /**
     * 处理定妆参考图 AI 生成并直接入库定妆组
     *
     * @param args MCP 工具入参
     * @return 紧缩入库回执
     */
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

    /**
     * 处理短剧分镜首帧 AI 生成并自动追加到单镜 Takes 池
     *
     * @param args MCP 工具入参
     * @return 紧缩回执
     */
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
                    "未提供 prompt 且该镜头尚未配置 imagePrompt，请先传入 prompt 或调用 update_shot_prompts 写入首帧生图提示词");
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

    /**
     * 处理通用生图及可选单集竖版封面落库
     *
     * @param args MCP 工具入参
     * @return 生图结果回执
     */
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

    /**
     * 提取单个镜头已绑定角色与场景的主参考图地址（去重，最多 3 张）
     *
     * @param workId 作品ID
     * @param shot   目标镜头视图
     * @return 参考图 URL/DataURI 列表
     */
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

    /**
     * 在定妆组列表中优先按指定组ID、否则按设定条目默认组提取主参考图
     *
     * @param groups  全部定妆组
     * @param assetId 设定条目ID
     * @param groupId 可选指定组ID
     * @return 主参考图 URL/DataURI 或 null
     */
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
