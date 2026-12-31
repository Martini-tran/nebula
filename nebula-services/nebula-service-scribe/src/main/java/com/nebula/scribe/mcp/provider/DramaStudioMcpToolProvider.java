package com.nebula.scribe.mcp.provider;

import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.CastingGroupSaveRequest;
import com.nebula.scribe.dto.CastingGroupUpdateRequest;
import com.nebula.scribe.dto.CastingImageUpdateRequest;
import com.nebula.scribe.dto.CastingImagesBatchAddRequest;
import com.nebula.scribe.dto.CharacterVoiceSaveRequest;
import com.nebula.scribe.dto.EpisodeDistributionSaveRequest;
import com.nebula.scribe.dto.ShotTakeDTO;
import com.nebula.scribe.dto.ShotVideoConfigDTO;
import com.nebula.scribe.dto.StoryboardEpisodeSaveRequest;
import com.nebula.scribe.dto.StoryboardEpisodeUpdateRequest;
import com.nebula.scribe.dto.StoryboardShotsSaveRequest;
import com.nebula.scribe.dto.WorkDistributionConfigSaveRequest;
import com.nebula.scribe.dto.WorkStyleBibleSaveRequest;
import com.nebula.scribe.mcp.service.ChapterParagraphs;
import com.nebula.scribe.mcp.service.ScribeMcpImagePreviewService;
import com.nebula.scribe.mcp.service.ScribeMcpPlotService;
import com.nebula.scribe.mcp.spi.ScribeMcpInputSchema;
import com.nebula.scribe.mcp.spi.ScribeMcpRichToolResult;
import com.nebula.scribe.mcp.spi.ScribeMcpScopes;
import com.nebula.scribe.mcp.spi.ScribeMcpToolArgs;
import com.nebula.scribe.mcp.spi.ScribeMcpToolContext;
import com.nebula.scribe.mcp.spi.ScribeMcpToolKind;
import com.nebula.scribe.mcp.spi.ScribeMcpToolProvider;
import com.nebula.scribe.mcp.spi.ScribeMcpToolSpec;
import com.nebula.scribe.media.ScribeMediaStorageService;
import com.nebula.scribe.service.ScribeCastingService;
import com.nebula.scribe.service.ScribeChapterService;
import com.nebula.scribe.service.ScribeDistributionService;
import com.nebula.scribe.service.ScribeLoreService;
import com.nebula.scribe.service.ScribePromptService;
import com.nebula.scribe.service.ScribeStoryboardService;
import com.nebula.scribe.service.ScribeTimelineService;
import com.nebula.scribe.vo.CastingGroupVO;
import com.nebula.scribe.vo.CastingImageVO;
import com.nebula.scribe.vo.LoreEntryVO;
import com.nebula.scribe.vo.ScribeMediaUploadVO;
import com.nebula.scribe.vo.StoryboardEpisodeVO;
import com.nebula.scribe.vo.StoryboardShotVO;
import com.nebula.scribe.vo.TimelineEventVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 短剧视觉定妆、分镜台与多平台发行 MCP 工具提供者（意图级收敛版 · 6 工具）
 * 1. {@code get_drama_context} 聚合剧集列表、发行状态与单集制片包（支持 {@code includePreview=true} 多模态审图）
 * 2. {@code list_casting_groups}、{@code save_casting}、{@code save_episode}、{@code save_shot_media} 与 {@code save_distribution} 覆盖全流程制片写入
 *
 * @date: 2026-12-26 17:55:00
 * @author xiangqian
 */
@Slf4j
@Component
public class DramaStudioMcpToolProvider implements ScribeMcpToolProvider {

    /**
     * 单次审图预览默认最多返回的缩略图数量
     */
    private static final int DEFAULT_MAX_PREVIEW_IMAGES = 6;

    /**
     * 单次审图预览允许返回的缩略图数量上限
     */
    private static final int MAX_PREVIEW_IMAGES_LIMIT = 12;

    /**
     * 审图模式下 JSON 文本中替代内联 DataURI 的占位说明（避免重复塞爆文本上下文）
     */
    private static final String OMITTED_DATA_URI_PLACEHOLDER = "<omitted-data-uri-see-image-content>";

    private final ScribeCastingService castingService;
    private final ScribeStoryboardService storyboardService;
    private final ScribeDistributionService distributionService;

    @Autowired(required = false)
    private ScribePromptService promptService;

    @Autowired(required = false)
    private ScribeLoreService loreService;

    private final ScribeChapterService chapterService;
    private final ScribeTimelineService timelineService;
    private final ScribeMcpPlotService plotService;
    private final ScribeMediaStorageService mediaStorageService;
    private final ScribeMcpImagePreviewService imagePreviewService;

    @Autowired
    public DramaStudioMcpToolProvider(ScribeCastingService castingService,
                                      ScribeStoryboardService storyboardService,
                                      ScribeDistributionService distributionService,
                                      ScribeChapterService chapterService,
                                      ScribeTimelineService timelineService,
                                      ScribeMcpPlotService plotService,
                                      ScribeMediaStorageService mediaStorageService,
                                      ScribeMcpImagePreviewService imagePreviewService) {
        this.castingService = castingService;
        this.storyboardService = storyboardService;
        this.distributionService = distributionService;
        this.chapterService = chapterService;
        this.timelineService = timelineService;
        this.plotService = plotService;
        this.mediaStorageService = mediaStorageService;
        this.imagePreviewService = imagePreviewService != null
                ? imagePreviewService
                : new ScribeMcpImagePreviewService();
    }

    public DramaStudioMcpToolProvider(ScribeCastingService castingService,
                                      ScribeStoryboardService storyboardService,
                                      ScribeDistributionService distributionService,
                                      ScribeChapterService chapterService,
                                      ScribeTimelineService timelineService,
                                      ScribeMcpPlotService plotService,
                                      ScribeMediaStorageService mediaStorageService) {
        this(castingService, storyboardService, distributionService, chapterService,
                timelineService, plotService, mediaStorageService, new ScribeMcpImagePreviewService());
    }

    @Override
    public String groupId() {
        return "drama";
    }

    @Override
    public String groupName() {
        return "短剧定妆、分镜与发行";
    }

    @Override
    public String groupDescription() {
        return "打通视觉定妆图集组、全剧画风圣经、角色音色、分镜拆解、AI 生图/生视频单镜回写与多平台短剧发行矩阵。";
    }

    @Override
    public int order() {
        return 40;
    }

    /**
     * 注册短剧制片域 6 个意图级 MCP 工具
     *
     * @param ctx MCP 公共上下文
     * @return 工具规范列表
     */
    @Override
    public List<ScribeMcpToolSpec> provide(ScribeMcpToolContext ctx) {
        ScribeMcpInputSchema imageAddItemSchema = ScribeMcpInputSchema.object()
                .string("url", "图片URL")
                .oneOf("role", "视角", "front", "turnaround", "full_body", "profile",
                        "expression", "action", "establishing", "lighting", "detail", "other")
                .string("label", "标题")
                .string("note", "备注")
                .bool("isPrimary", "是否主图")
                .string("fileName", "文件名")
                .integer("width", "宽px", 1, 20000)
                .integer("height", "高px", 1, 20000)
                .required("url", "role");

        ScribeMcpInputSchema shotBindingSchema = ScribeMcpInputSchema.object()
                .id("characterId", "角色设定ID")
                .string("groupId", "定妆组ID")
                .required("characterId");

        ScribeMcpInputSchema shotTakeSchema = ScribeMcpInputSchema.object()
                .string("id", "TakeID")
                .string("label", "名称")
                .oneOf("kind", "类型", "keyframe", "video")
                .string("imageUrl", "首帧URL")
                .string("videoUrl", "视频URL")
                .string("model", "模型")
                .string("seed", "种子")
                .string("note", "备注")
                .bool("selected", "是否选定")
                .string("createTime", "时间")
                .required("imageUrl");

        ScribeMcpInputSchema shotVideoConfigSchema = ScribeMcpInputSchema.object()
                .oneOf("mode", "模式：i2v/first_last_frame/v2v_depth_control",
                        "i2v", "first_last_frame", "v2v_depth_control")
                .oneOf("speed", "速度：very_slow/slow(推荐)/normal",
                        "very_slow", "slow", "normal")
                .number("motionStrength", "运动幅度(0.1~1.0，默认0.35)", 0.1, 1.0)
                .number("imageFidelity", "原图忠实度(0.1~1.0，默认0.85)", 0.1, 1.0)
                .oneOf("promptLang", "提示词语言：auto/zh/en",
                        "auto", "zh", "en")
                .string("stabilityAnchor", "极短身份/空间防漂移锁词")
                .bool("attachCastingRefs", "是否自动附带绑定角色定妆主图，默认true");

        ScribeMcpInputSchema shotItemSchema = ScribeMcpInputSchema.object()
                .string("id", "已有镜头ID，新建留空")
                .integer("durationSec", "时长(秒)", 1, 120)
                .oneOf("shotSize", "景别", "extreme_closeup", "closeup", "medium_close", "medium", "full", "wide")
                .oneOf("cameraMove", "运镜", "static", "push_in", "pull_out", "pan", "follow", "orbit", "handheld")
                .oneOf("cameraAngle", "机位", "eye", "low", "high", "ots", "dutch")
                .oneOf("continuity", "续接", "cut", "carry_tail", "shot_reverse", "j_cut", "l_cut")
                .string("transitionNote", "转场提醒")
                .id("sourceChapterId", "来源章节ID")
                .integers("sourceParagraphs", "来源段落序号(1-indexed)")
                .string("sourceQuote", "原文摘录")
                .id("timelineEventId", "时间线ID")
                .oneOf("beatType", "节拍", "hook", "setup", "conflict", "twist", "climax", "cliffhanger")
                .integer("tension", "张力(1~5)", 1, 5)
                .arrayOfObjects("characterBindings", "角色造型绑定", shotBindingSchema)
                .id("locationId", "场景设定ID")
                .string("locationGroupId", "场景定妆组ID")
                .ids("itemIds", "道具设定ID列表")
                .string("visualAction", "画面动作构图")
                .string("dialogue", "台词/独白")
                .id("speakerId", "说话角色ID")
                .oneOf("voiceMode", "口型模式", "lipsync", "vo", "os", "silent")
                .string("sfx", "音效BGM")
                .string("imagePrompt", "首帧生图词(含外貌/材质/画风)")
                .string("videoPrompt", "I2V动静分离词(仅动作/微物理/运镜/护栏)")
                .nestedObject("videoConfig", "生视频控速防漂移配置", shotVideoConfigSchema)
                .oneOf("status", "状态", "draft", "keyframe_ready", "video_ready", "approved")
                .arrayOfObjects("takes", "抽卡版本池", shotTakeSchema)
                .required("visualAction");

        ScribeMcpInputSchema releaseItemSchema = ScribeMcpInputSchema.object()
                .oneOf("platform", "平台", "hongguo", "douyin", "wechat_channels", "kuaishou", "bilibili", "overseas")
                .oneOf("status", "状态", "unscheduled", "reviewing", "scheduled", "published", "rejected")
                .string("customTitle", "定制标题")
                .strings("hashtags", "话题标签")
                .string("publishAt", "发布时间(YYYY-MM-DD HH:mm)")
                .string("publishUrl", "上线链接")
                .string("reviewNote", "审核备注")
                .integer("views", "播放量", 0, Integer.MAX_VALUE)
                .number("completionRate", "完播率(%)", 0, 100)
                .required("platform", "status");

        return List.of(
                new ScribeMcpToolSpec(
                        "get_drama_context",
                        "获取短剧概览、发行或单集制片包（支持审图）",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "短剧聚合查询：不传 episodeId 返回全剧列表与发行概览；传 episodeId 返回单集制片包（镜头、1-indexed原文、设定、定妆、画风、音色与提示词体检）；传 includePreview=true 返回 JPEG 缩略图供多模态审图。",
                        "审图建议指定 shotId，单次最多 12 张缩略图。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("episodeId", "分镜集ID（留空返全剧概览）")
                                .bool("includeShots", "全剧模式是否附带镜头，默认false")
                                .bool("includeDistribution", "全剧模式是否附带发行状态，默认true")
                                .bool("includePreview", "单集模式是否返回JPEG缩略图，默认false")
                                .id("shotId", "审图可选：仅预览指定镜头全部Take")
                                .bool("allTakes", "审图是否返回全部Take")
                                .integer("maxPreviewImages", "最大缩略图数(1~12，默认6)", 1, MAX_PREVIEW_IMAGES_LIMIT)
                                .integer("maxEdge", "最长边像素(256~768，默认512)", 256, 768)
                                .required("workId")
                                .build(),
                        args -> getDramaContext(args, ctx)),

                new ScribeMcpToolSpec(
                        "list_casting_groups",
                        "列出定妆图集组（支持审图）",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "列出作品定妆图集组及参考图，可按 characterId/groupId 过滤；includePreview=true 返回 JPEG 缩略图供审图并设主图。",
                        "默认最多 6 张缩略图（上限 12）。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("characterId", "可选资产设定ID")
                                .id("groupId", "可选定妆组ID")
                                .bool("includePreview", "是否返回JPEG缩略图，默认false")
                                .integer("maxPreviewImages", "最大缩略图数(1~12，默认6)", 1, MAX_PREVIEW_IMAGES_LIMIT)
                                .integer("maxEdge", "最长边像素(256~768，默认512)", 256, 768)
                                .required("workId")
                                .build(),
                        args -> listCastingGroups(args, ctx)),

                new ScribeMcpToolSpec(
                        "save_casting",
                        "管理画风圣经、音色与定妆组",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "按 action 写入：style_bible(全剧画风)、voice(角色音色)、group(新建/更新定妆组)、add_images(批量追加参考图URL)、set_primary_image(按imageId/1-indexed imageIndex设主图)。",
                        "AI直接生定妆图请用 generate_casting_image。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .oneOf("action", "操作", "style_bible", "voice", "group", "add_images", "set_primary_image")
                                .id("groupId", "定妆组ID")
                                .id("characterId", "资产设定ID(voice/group新建必填)")
                                .string("name", "group名称")
                                .string("description", "group说明")
                                .string("episodeScope", "适用集数")
                                .string("style", "画风编码")
                                .string("aspectRatio", "画幅如9:16")
                                .string("paletteNote", "色彩光影")
                                .string("cameraLanguage", "镜头质感")
                                .string("stylePrompt", "全局正向词")
                                .string("visualPrompt", "组一致性正向词")
                                .string("negativePrompt", "负向排除词")
                                .bool("isDefault", "是否默认组")
                                .oneOf("status", "状态", "draft", "locked")
                                .string("voiceTone", "voice声线")
                                .number("speakingRate", "语速(字/秒，默认4.5)", 1.5, 10.0)
                                .string("emotionStyle", "情绪基调")
                                .string("ttsVoiceId", "TTS音色ID")
                                .string("sampleNote", "配音备注")
                                .arrayOfObjects("items", "add_images图片列表", imageAddItemSchema)
                                .id("imageId", "主图ID")
                                .integer("imageIndex", "主图序号(1-indexed)", 1, 200)
                                .oneOf("role", "同步改视角", "front", "turnaround", "full_body", "profile",
                                        "expression", "action", "establishing", "lighting", "detail", "other")
                                .string("label", "图片标题")
                                .string("note", "图片备注")
                                .required("workId", "action")
                                .build(),
                        args -> saveCasting(args, ctx)),

                new ScribeMcpToolSpec(
                        "save_episode",
                        "保存分镜集骨架、整集镜头或单镜改词",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "按入参路由：1) episodeId+shotId 局部更新单镜 imagePrompt/videoPrompt/videoConfig（保留Takes）；2) episodeId+shots 整集保存（已有镜头须传 overwrite=true）；3) 新建/更新剧集骨架。",
                        "imagePrompt 与 videoPrompt 严格分离；已有镜头覆写须传 overwrite=true。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("episodeId", "分镜集ID（不传新建）")
                                .integer("episodeNo", "集号(新建必填)", 1, 9999)
                                .string("title", "标题(新建必填)")
                                .ids("chapterIds", "来源章节ID列表")
                                .ids("timelineEventIds", "时间线事件ID列表")
                                .string("aspectRatio", "画幅，默认9:16")
                                .integer("targetDurationSec", "目标集长(秒，默认75)", 10, 1800)
                                .string("hook", "开篇钩子")
                                .string("climax", "本集爆点")
                                .string("cliffhanger", "集尾卡点")
                                .bool("overwrite", "已有镜头是否确认覆盖，默认false")
                                .arrayOfObjects("shots", "整集有序镜头列表", shotItemSchema)
                                .id("shotId", "单镜改词：目标镜头ID")
                                .string("imagePrompt", "单镜改词：首帧生图词")
                                .string("videoPrompt", "单镜改词：I2V动静分离词")
                                .nestedObject("videoConfig", "单镜改词：控速防漂移配置", shotVideoConfigSchema)
                                .required("workId")
                                .build(),
                        args -> saveEpisodeUnified(args, ctx)).withAnnotations(true, false, false),

                new ScribeMcpToolSpec(
                        "save_shot_media",
                        "上传/转存镜头素材或切换主 Take",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "1) action=upload_or_append(默认)：Base64(≤15MB)上传或外部URL永久转存MinIO并追加Take（传视频省略imageUrl自动继承现有首帧）；2) action=select_take：按 takeId/1-indexed takeIndex 切换入片主图。",
                        ">15MB本地视频走流式接口 POST /api/scribe/media/works/{workId}/episodes/{episodeId}/shots/{shotId}/takes/upload。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .oneOf("action", "操作：upload_or_append(默认)/select_take",
                                        "upload_or_append", "select_take")
                                .id("episodeId", "分镜集ID")
                                .id("shotId", "镜头ID")
                                .string("takeId", "select_take目标TakeID")
                                .integer("takeIndex", "select_take序号(1-indexed)", 1, 200)
                                .oneOf("kind", "素材类型", "keyframe", "video")
                                .string("imageUrl", "首帧/封面URL")
                                .string("imageBase64", "首帧Base64(≤15MB)")
                                .string("videoUrl", "外部视频URL(默认转存MinIO)")
                                .string("videoBase64", "短视频Base64(≤15MB)")
                                .string("fileName", "文件名")
                                .string("mimeType", "MIME类型")
                                .bool("persistToStorage", "外部URL是否转存MinIO，默认true")
                                .string("label", "Take名称")
                                .string("model", "模型名")
                                .string("seed", "随机种子")
                                .string("note", "备注")
                                .bool("select", "是否设为选定，默认true")
                                .oneOf("nextStatus", "更新后镜头状态",
                                        "draft", "keyframe_ready", "video_ready", "approved")
                                .required("workId")
                                .build(),
                        this::saveShotMedia).withAnnotations(false, false, true),

                new ScribeMcpToolSpec(
                        "save_distribution",
                        "保存发行总配置或单集排期",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "不传 episodeId 保存作品级发行配置；传 episodeId 保存单集制片阶段、解锁策略、封面文案与多平台排期 releases。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("episodeId", "分镜集ID（留空为作品级配置）")
                                .strings("enabledPlatforms", "作品级：启用平台列表")
                                .oneOf("monetizationModel", "作品级：变现模式", "free_ad", "freemium_paywall", "platform_buyout")
                                .integer("freeEpisodeLimit", "作品级：免费试看集数", 0, 9999)
                                .string("filingNumber", "备案号")
                                .string("promoTagline", "核心卖点")
                                .strings("defaultHashtags", "默认标签")
                                .integer("plannedTotalEpisodes", "作品级：计划总集数", 1, 9999)
                                .oneOf("stage", "单集级：制片阶段", "planning", "storyboarding", "producing", "editing", "ready", "published")
                                .oneOf("accessType", "单集级：解锁策略", "free", "ad_unlock", "paid")
                                .date("plannedReleaseDate", "计划上线日期")
                                .string("coverUrl", "9:16封面URL")
                                .string("coverTitle", "封面花字文案")
                                .string("producerNote", "制片备注")
                                .arrayOfObjects("releases", "单集级：各平台发布记录", releaseItemSchema)
                                .required("workId")
                                .build(),
                        args -> saveDistribution(args, ctx))
        );
    }

    /**
     * 路由短剧只读聚合查询（整剧概览+发行状态 或 单集完整制片包）
     */
    private Object getDramaContext(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        Long episodeId = args.optionalId("episodeId");
        if (episodeId != null) {
            return getEpisodePack(args, ctx);
        }
        Long workId = args.id("workId");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("workId", String.valueOf(workId));
        out.put("episodes", listEpisodes(args));
        if (args.bool("includeDistribution", true)) {
            Map<String, Object> dist = new LinkedHashMap<>();
            dist.put("config", distributionService.getConfig(workId));
            dist.put("episodes", distributionService.listEpisodeDistributions(workId));
            out.put("distribution", dist);
        }
        return out;
    }

    /**
     * 路由定妆、画风圣经与音色写入操作
     */
    private Object saveCasting(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        String action = args.requiredString("action");
        return switch (action) {
            case "style_bible" -> {
                WorkStyleBibleSaveRequest req = new WorkStyleBibleSaveRequest();
                req.setStyle(args.requiredString("style"));
                req.setAspectRatio(args.requiredString("aspectRatio"));
                req.setPaletteNote(args.string("paletteNote"));
                req.setCameraLanguage(args.string("cameraLanguage"));
                req.setStylePrompt(args.string("stylePrompt"));
                req.setNegativePrompt(args.string("negativePrompt"));
                ctx.validate(req);
                yield castingService.saveStyleBible(args.id("workId"), req);
            }
            case "voice" -> {
                CharacterVoiceSaveRequest req = new CharacterVoiceSaveRequest();
                req.setVoiceTone(args.requiredString("voiceTone"));
                req.setSpeakingRate(args.optionalDecimal("speakingRate"));
                req.setEmotionStyle(args.string("emotionStyle"));
                req.setTtsVoiceId(args.string("ttsVoiceId"));
                req.setSampleNote(args.string("sampleNote"));
                ctx.validate(req);
                yield castingService.saveVoice(args.id("workId"), args.id("characterId"), req);
            }
            case "group" -> saveCastingGroup(args, ctx);
            case "add_images" -> {
                CastingImagesBatchAddRequest req = ctx.convertAndValidate(
                        Map.of("items", args.raw().get("items")),
                        CastingImagesBatchAddRequest.class);
                yield castingService.addImages(args.id("workId"), args.id("groupId"), req);
            }
            case "set_primary_image" -> setCastingPrimaryImage(args, ctx);
            default -> throw new IllegalArgumentException(
                    "不支持的 action: " + action + "，请传 style_bible / voice / group / add_images / set_primary_image");
        };
    }

    /**
     * 统一路由分镜集骨架保存、整集镜头保存与单镜提示词精准更新
     */
    private Object saveEpisodeUnified(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        Long workId = args.id("workId");
        Long episodeId = args.optionalId("episodeId");
        Long shotId = args.optionalId("shotId");
        boolean hasShots = args.raw().get("shots") instanceof List<?>;

        // 模式 1：单镜精准更新生图词 / 视频词 / 控速配置
        if (shotId != null && !hasShots) {
            if (episodeId == null) {
                throw new IllegalArgumentException("单镜改词模式下必须提供 episodeId");
            }
            Object rawCfg = args.raw().get("videoConfig");
            ShotVideoConfigDTO videoConfig = rawCfg != null
                    ? ctx.convertAndValidate(rawCfg, ShotVideoConfigDTO.class)
                    : null;
            String imagePrompt = args.raw().containsKey("imagePrompt")
                    ? (args.string("imagePrompt") != null ? args.string("imagePrompt") : "")
                    : null;
            String videoPrompt = args.raw().containsKey("videoPrompt")
                    ? (args.string("videoPrompt") != null ? args.string("videoPrompt") : "")
                    : null;
            return plotService.updateShotPrompts(workId, episodeId, shotId, imagePrompt, videoPrompt, videoConfig);
        }

        boolean hasSkeletonFields = args.has("episodeNo") || args.has("title") || args.has("chapterIds")
                || args.has("timelineEventIds") || args.has("aspectRatio") || args.has("targetDurationSec")
                || args.has("hook") || args.has("climax") || args.has("cliffhanger");

        // 模式 2：仅保存整集镜头
        if (episodeId != null && hasShots && !hasSkeletonFields) {
            return saveEpisodeShotsGuarded(args, ctx, episodeId);
        }

        // 模式 3：新建或更新分镜集骨架（若同时传了 shots，继续保存镜头）
        StoryboardEpisodeVO ep = saveEpisode(args, ctx);
        if (!hasShots) {
            return ep;
        }
        Long resolvedEpId = episodeId != null ? episodeId : Long.parseLong(ep.getId());
        return saveEpisodeShotsGuarded(args, ctx, resolvedEpId);
    }

    /**
     * 统一路由分镜媒体上传/Take 追加与已有 Take 主图切换
     */
    private Object saveShotMedia(ScribeMcpToolArgs args) {
        String action = args.string("action");
        boolean hasMediaInput = StringUtils.hasText(args.string("imageUrl"))
                || StringUtils.hasText(args.string("imageBase64"))
                || StringUtils.hasText(args.string("videoUrl"))
                || StringUtils.hasText(args.string("videoBase64"));

        if ("select_take".equals(action)
                || (!StringUtils.hasText(action) && !hasMediaInput
                && (StringUtils.hasText(args.string("takeId")) || args.optionalInt("takeIndex") != null))) {
            return plotService.selectShotTake(
                    args.id("workId"),
                    args.id("episodeId"),
                    args.id("shotId"),
                    args.string("takeId"),
                    args.optionalInt("takeIndex"),
                    args.string("nextStatus"));
        }
        return uploadStoryboardMedia(args);
    }

    /**
     * 统一路由作品级与单集级发行配置保存
     */
    private Object saveDistribution(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        Long workId = args.id("workId");
        Long episodeId = args.optionalId("episodeId");
        if (episodeId == null) {
            WorkDistributionConfigSaveRequest req = new WorkDistributionConfigSaveRequest();
            req.setEnabledPlatforms(args.stringList("enabledPlatforms"));
            req.setMonetizationModel(args.requiredString("monetizationModel"));
            req.setFreeEpisodeLimit(args.optionalInt("freeEpisodeLimit"));
            req.setFilingNumber(args.string("filingNumber"));
            req.setPromoTagline(args.string("promoTagline"));
            req.setDefaultHashtags(args.stringList("defaultHashtags"));
            req.setPlannedTotalEpisodes(args.optionalInt("plannedTotalEpisodes"));
            ctx.validate(req);
            return distributionService.saveConfig(workId, req);
        }
        Map<String, Object> body = args.pick(List.of(
                "stage", "accessType", "plannedReleaseDate",
                "coverUrl", "coverTitle", "producerNote", "releases"));
        EpisodeDistributionSaveRequest req = ctx.convertAndValidate(body, EpisodeDistributionSaveRequest.class);
        return distributionService.saveEpisodeDistribution(workId, episodeId, req);
    }

    private Object listCastingGroups(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        Long workId = args.id("workId");
        Long characterId = args.optionalId("characterId");
        Long groupId = args.optionalId("groupId");
        List<CastingGroupVO> groups = castingService.listGroups(workId, characterId);
        if (groupId != null) {
            String targetGroupId = String.valueOf(groupId);
            groups = groups.stream()
                    .filter(g -> targetGroupId.equals(g.getId()))
                    .toList();
        }
        if (!args.bool("includePreview", false)) {
            return groups;
        }

        int maxImages = clampPreviewLimit(args.optionalInt("maxPreviewImages"));
        Integer maxEdge = args.optionalInt("maxEdge");
        List<ScribeMcpRichToolResult.PreviewImage> previews = new ArrayList<>();
        int skipped = 0;
        boolean truncated = false;

        for (CastingGroupVO group : groups) {
            if (group.getImages() == null || group.getImages().isEmpty()) {
                continue;
            }
            for (int i = 0; i < group.getImages().size(); i++) {
                CastingImageVO img = group.getImages().get(i);
                if (!StringUtils.hasText(img.getUrl())) {
                    continue;
                }
                if (previews.size() >= maxImages) {
                    truncated = true;
                    break;
                }
                ScribeMcpImagePreviewService.ThumbnailResult thumb = imagePreviewService.toThumbnail(img.getUrl(), maxEdge);
                if (thumb == null) {
                    skipped++;
                    continue;
                }
                int seq = previews.size() + 1;
                String caption = String.format(
                        "[定妆图 #%d] groupId=%s (%s), imageId=%s, imageIndex=%d, role=%s, label=%s, isPrimary=%s, thumb=%dx%d",
                        seq,
                        safeStr(group.getId()),
                        safeStr(group.getName()),
                        safeStr(img.getId()),
                        i + 1,
                        safeStr(img.getRole()),
                        safeStr(img.getLabel()),
                        Boolean.TRUE.equals(img.getIsPrimary()),
                        thumb.width(),
                        thumb.height());
                previews.add(new ScribeMcpRichToolResult.PreviewImage(caption, thumb.mimeType(), thumb.base64Data()));
            }
            if (truncated) {
                break;
            }
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("returnedImages", previews.size());
        summary.put("skippedImages", skipped);
        summary.put("truncatedByLimit", truncated);
        summary.put("maxPreviewImages", maxImages);
        summary.put("maxEdge", maxEdge != null ? maxEdge : ScribeMcpImagePreviewService.DEFAULT_MAX_EDGE);
        summary.put("nextActionHint", "审图完成后可直接调用 save_casting(action='set_primary_image', workId, groupId, imageId 或 imageIndex) 切换本组主参考图");

        @SuppressWarnings("unchecked")
        Map<String, Object> payload = (Map<String, Object>) sanitizeInlineDataUris(
                ctx.convert(Map.of("groups", groups), Map.class));
        payload.put("previewSummary", summary);

        log.info("MCP list_casting_groups 审图预览完成, workId={}, groupCount={}, returnedImages={}, skippedImages={}",
                workId, groups.size(), previews.size(), skipped);
        return new ScribeMcpRichToolResult(payload, previews);
    }

    private Object getEpisodePack(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        Long workId = args.id("workId");
        Long episodeId = args.id("episodeId");
        String targetId = String.valueOf(episodeId);
        StoryboardEpisodeVO episode = storyboardService.listEpisodes(workId).stream()
                .filter(ep -> targetId.equals(ep.getId()))
                .findFirst()
                .orElseThrow(() -> new BizException(HttpStatus.NOT_FOUND, "分镜集不存在"));

        Set<Long> chapterIds = new LinkedHashSet<>();
        if (episode.getChapterIds() != null) {
            chapterIds.addAll(episode.getChapterIds());
        }
        Set<Long> timelineIds = new LinkedHashSet<>();
        if (episode.getTimelineEventIds() != null) {
            timelineIds.addAll(episode.getTimelineEventIds());
        }
        Set<Long> assetIds = new LinkedHashSet<>();
        int totalDurationSec = 0;
        for (StoryboardShotVO shot : episode.getShots()) {
            totalDurationSec += shot.getDurationSec() != null ? shot.getDurationSec() : 0;
            if (shot.getSourceChapterId() != null) {
                chapterIds.add(shot.getSourceChapterId());
            }
            if (shot.getTimelineEventId() != null) {
                timelineIds.add(shot.getTimelineEventId());
            }
            if (shot.getCharacterBindings() != null) {
                shot.getCharacterBindings().forEach(b -> {
                    if (b.getCharacterId() != null) {
                        assetIds.add(b.getCharacterId());
                    }
                });
            }
            if (shot.getLocationId() != null) {
                assetIds.add(shot.getLocationId());
            }
            if (shot.getSpeakerId() != null) {
                assetIds.add(shot.getSpeakerId());
            }
            if (shot.getItemIds() != null) {
                shot.getItemIds().forEach(iid -> {
                    if (iid != null) {
                        assetIds.add(iid);
                    }
                });
            }
        }

        List<Map<String, Object>> sourceChapters = chapterIds.stream()
                .map(cid -> ChapterParagraphs.toStructuredChapter(chapterService.detail(workId, cid)))
                .toList();
        List<TimelineEventVO> linkedTimeline = timelineIds.isEmpty()
                ? List.of()
                : timelineService.list(workId).stream()
                .filter(ev -> timelineIds.contains(ev.getId()))
                .toList();
        List<CastingGroupVO> referencedCasting = assetIds.isEmpty()
                ? List.of()
                : castingService.listGroups(workId, null).stream()
                .filter(g -> assetIds.contains(g.getCharacterId()))
                .toList();
        List<LoreEntryVO> referencedLore = (loreService == null || assetIds.isEmpty())
                ? List.of()
                : assetIds.stream()
                .map(aid -> {
                    try {
                        return loreService.detail(workId, aid);
                    } catch (Exception ignored) {
                        return null;
                    }
                })
                .filter(e -> e != null)
                .toList();

        List<Map<String, Object>> promptDiagnostics = new ArrayList<>(episode.getShots().size());
        for (int i = 0; i < episode.getShots().size(); i++) {
            StoryboardShotVO s = episode.getShots().get(i);
            String imgP = s.getImagePrompt() != null ? s.getImagePrompt().trim() : "";
            String vidP = s.getVideoPrompt() != null ? s.getVideoPrompt().trim() : "";
            boolean hasKeyframe = s.getTakes() != null && s.getTakes().stream()
                    .anyMatch(t -> t != null && StringUtils.hasText(t.getImageUrl()));
            boolean hasVideo = s.getTakes() != null && s.getTakes().stream()
                    .anyMatch(t -> t != null && StringUtils.hasText(t.getVideoUrl()));
            Map<String, Object> diag = new LinkedHashMap<>();
            diag.put("shotCode", String.format("S%02d", i + 1));
            diag.put("shotId", s.getId());
            diag.put("hasImagePrompt", !imgP.isEmpty());
            diag.put("hasVideoPrompt", !vidP.isEmpty());
            diag.put("promptsDuplicated", !imgP.isEmpty() && imgP.equals(vidP));
            diag.put("hasKeyframeTake", hasKeyframe);
            diag.put("hasVideoTake", hasVideo);
            diag.put("promptLang", s.getVideoConfig() != null && StringUtils.hasText(s.getVideoConfig().getPromptLang())
                    ? s.getVideoConfig().getPromptLang()
                    : "auto");
            promptDiagnostics.add(diag);
        }

        Map<String, Object> pack = new LinkedHashMap<>();
        pack.put("episode", episode);
        pack.put("shotCount", episode.getShots().size());
        pack.put("totalDurationSec", totalDurationSec);
        pack.put("sourceChapters", sourceChapters);
        pack.put("timelineEvents", linkedTimeline);
        pack.put("referencedLore", referencedLore);
        pack.put("castingGroups", referencedCasting);
        pack.put("promptDiagnostics", promptDiagnostics);
        pack.put("styleBible", castingService.getStyleBible(workId));
        pack.put("characterVoices", castingService.listVoices(workId));
        if (promptService != null) {
            List<Map<String, Object>> policies = promptService.listTemplates("scribe.video.policy.", null).stream()
                    .map(t -> {
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("promptCode", t.get("promptCode"));
                        item.put("name", t.get("name"));
                        item.put("remark", t.get("remark"));
                        return item;
                    })
                    .toList();
            pack.put("availableVideoPolicies", policies);
            pack.put("policySelectionReminder",
                    "生成或批量改写 videoPrompt 前，如用户尚未指定平台过审策略或明确表示不使用，请先列出 availableVideoPolicies 请用户选择要套用的过审策略模板（可多选或选择不使用），待用户确认后再结合对应模板生成最终提示词。");
        }

        if (!args.bool("includePreview", false)) {
            return pack;
        }

        Long shotIdFilter = args.optionalId("shotId");
        String shotIdFilterStr = shotIdFilter != null ? String.valueOf(shotIdFilter) : null;
        boolean allTakes = args.has("allTakes")
                ? args.bool("allTakes", false)
                : (shotIdFilter != null);
        int maxImages = clampPreviewLimit(args.optionalInt("maxPreviewImages"));
        Integer maxEdge = args.optionalInt("maxEdge");

        List<ScribeMcpRichToolResult.PreviewImage> previews = new ArrayList<>();
        int skipped = 0;
        boolean truncated = false;

        List<StoryboardShotVO> shots = episode.getShots();
        for (int sIdx = 0; sIdx < shots.size(); sIdx++) {
            StoryboardShotVO shot = shots.get(sIdx);
            if (shotIdFilterStr != null && !shotIdFilterStr.equals(shot.getId())) {
                continue;
            }
            List<ShotTakeDTO> takes = shot.getTakes();
            if (takes == null || takes.isEmpty()) {
                continue;
            }
            String shotCode = String.format("S%02d", sIdx + 1);
            List<Integer> targetTakeIndices = selectTakeIndicesForPreview(takes, allTakes);
            for (int tIdx : targetTakeIndices) {
                ShotTakeDTO take = takes.get(tIdx);
                if (!StringUtils.hasText(take.getImageUrl())) {
                    continue;
                }
                if (previews.size() >= maxImages) {
                    truncated = true;
                    break;
                }
                ScribeMcpImagePreviewService.ThumbnailResult thumb =
                        imagePreviewService.toThumbnail(take.getImageUrl(), maxEdge);
                if (thumb == null) {
                    skipped++;
                    continue;
                }
                int seq = previews.size() + 1;
                String caption = String.format(
                        "[分镜图 #%d] %s (shotId=%s), takeId=%s, takeIndex=%d, kind=%s, label=%s, selected=%s, model=%s, thumb=%dx%d",
                        seq,
                        shotCode,
                        safeStr(shot.getId()),
                        safeStr(take.getId()),
                        tIdx + 1,
                        safeStr(take.getKind()),
                        safeStr(take.getLabel()),
                        Boolean.TRUE.equals(take.getSelected()),
                        safeStr(take.getModel()),
                        thumb.width(),
                        thumb.height());
                previews.add(new ScribeMcpRichToolResult.PreviewImage(caption, thumb.mimeType(), thumb.base64Data()));
            }
            if (truncated) {
                break;
            }
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("returnedImages", previews.size());
        summary.put("skippedImages", skipped);
        summary.put("truncatedByLimit", truncated);
        summary.put("maxPreviewImages", maxImages);
        summary.put("maxEdge", maxEdge != null ? maxEdge : ScribeMcpImagePreviewService.DEFAULT_MAX_EDGE);
        summary.put("shotIdFilter", shotIdFilterStr);
        summary.put("allTakes", allTakes);
        summary.put("nextActionHint", "审图完成后可直接调用 save_shot_media(action='select_take', workId, episodeId, shotId, takeId 或 takeIndex) 切换当前镜头入片主图");

        @SuppressWarnings("unchecked")
        Map<String, Object> sanitizedPack = (Map<String, Object>) sanitizeInlineDataUris(ctx.convert(pack, Map.class));
        sanitizedPack.put("previewSummary", summary);

        log.info("MCP get_drama_context 审图预览完成, workId={}, episodeId={}, shotIdFilter={}, allTakes={}, returnedImages={}, skippedImages={}",
                workId, episodeId, shotIdFilterStr, allTakes, previews.size(), skipped);
        return new ScribeMcpRichToolResult(sanitizedPack, previews);
    }

    private static List<Integer> selectTakeIndicesForPreview(List<ShotTakeDTO> takes, boolean allTakes) {
        if (allTakes) {
            List<Integer> all = new ArrayList<>(takes.size());
            for (int i = 0; i < takes.size(); i++) {
                all.add(i);
            }
            return all;
        }
        int fallback = -1;
        for (int i = 0; i < takes.size(); i++) {
            ShotTakeDTO take = takes.get(i);
            if (!StringUtils.hasText(take.getImageUrl())) {
                continue;
            }
            if (Boolean.TRUE.equals(take.getSelected())) {
                return List.of(i);
            }
            if (fallback < 0) {
                fallback = i;
            }
        }
        return fallback >= 0 ? List.of(fallback) : List.of();
    }

    private static int clampPreviewLimit(Integer requested) {
        if (requested == null) {
            return DEFAULT_MAX_PREVIEW_IMAGES;
        }
        return Math.max(1, Math.min(MAX_PREVIEW_IMAGES_LIMIT, requested));
    }

    @SuppressWarnings("unchecked")
    private static Object sanitizeInlineDataUris(Object node) {
        if (node instanceof String s) {
            return s.startsWith("data:image/") ? OMITTED_DATA_URI_PLACEHOLDER : s;
        }
        if (node instanceof Map<?, ?> map) {
            Map<Object, Object> out = new LinkedHashMap<>(map.size());
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                out.put(entry.getKey(), sanitizeInlineDataUris(entry.getValue()));
            }
            return out;
        }
        if (node instanceof List<?> list) {
            List<Object> out = new ArrayList<>(list.size());
            for (Object item : list) {
                out.add(sanitizeInlineDataUris(item));
            }
            return out;
        }
        return node;
    }

    private static String safeStr(String value) {
        return StringUtils.hasText(value) ? value.trim() : "-";
    }

    private Object listEpisodes(ScribeMcpToolArgs args) {
        List<StoryboardEpisodeVO> episodes = storyboardService.listEpisodes(args.id("workId"));
        if (args.bool("includeShots", false)) {
            return episodes;
        }
        return episodes.stream().map(ep -> {
            int totalSec = ep.getShots().stream()
                    .mapToInt(s -> s.getDurationSec() != null ? s.getDurationSec() : 0)
                    .sum();
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("id", ep.getId());
            summary.put("episodeNo", ep.getEpisodeNo());
            summary.put("title", ep.getTitle());
            summary.put("chapterIds", ep.getChapterIds());
            summary.put("timelineEventIds", ep.getTimelineEventIds());
            summary.put("aspectRatio", ep.getAspectRatio());
            summary.put("targetDurationSec", ep.getTargetDurationSec());
            summary.put("shotCount", ep.getShots().size());
            summary.put("totalDurationSec", totalSec);
            summary.put("hook", ep.getHook());
            summary.put("climax", ep.getClimax());
            summary.put("cliffhanger", ep.getCliffhanger());
            summary.put("updateTime", ep.getUpdateTime());
            return summary;
        }).toList();
    }

    private CastingGroupVO saveCastingGroup(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        Long workId = args.id("workId");
        Long groupId = args.optionalId("groupId");
        if (groupId == null) {
            CastingGroupSaveRequest req = new CastingGroupSaveRequest();
            req.setCharacterId(args.id("characterId"));
            req.setName(args.requiredString("name"));
            req.setDescription(args.string("description"));
            req.setEpisodeScope(args.string("episodeScope"));
            req.setStyle(args.has("style") ? args.string("style") : "cinematic_ancient");
            req.setAspectRatio(args.has("aspectRatio") ? args.string("aspectRatio") : "9:16");
            req.setVisualPrompt(args.string("visualPrompt"));
            req.setNegativePrompt(args.string("negativePrompt"));
            req.setIsDefault(args.optionalBool("isDefault"));
            req.setStatus(args.string("status"));
            ctx.validate(req);
            return castingService.createGroup(workId, req);
        }

        CastingGroupUpdateRequest req = new CastingGroupUpdateRequest();
        req.setName(args.string("name"));
        req.setDescription(args.string("description"));
        req.setEpisodeScope(args.string("episodeScope"));
        req.setStyle(args.string("style"));
        req.setAspectRatio(args.string("aspectRatio"));
        req.setVisualPrompt(args.string("visualPrompt"));
        req.setNegativePrompt(args.string("negativePrompt"));
        req.setIsDefault(args.optionalBool("isDefault"));
        req.setStatus(args.string("status"));
        ctx.validate(req);
        return castingService.updateGroup(workId, groupId, req);
    }

    private CastingGroupVO setCastingPrimaryImage(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        Long workId = args.id("workId");
        Long groupId = args.id("groupId");
        Long imageId = args.optionalId("imageId");
        if (imageId == null) {
            Integer imageIndex = args.optionalInt("imageIndex");
            if (imageIndex == null) {
                throw new BizException(HttpStatus.BAD_REQUEST, "请指定要设为主图的图片ID（imageId）或图片序号（imageIndex，从 1 开始）");
            }
            String groupIdStr = String.valueOf(groupId);
            CastingGroupVO group = castingService.listGroups(workId, null).stream()
                    .filter(g -> groupIdStr.equals(g.getId()))
                    .findFirst()
                    .orElseThrow(() -> new BizException(HttpStatus.NOT_FOUND, "定妆图集组不存在"));
            if (group.getImages() == null || group.getImages().isEmpty()) {
                throw new BizException(HttpStatus.BAD_REQUEST, "该定妆图集组当前没有任何参考图");
            }
            if (imageIndex < 1 || imageIndex > group.getImages().size()) {
                throw new BizException(HttpStatus.BAD_REQUEST,
                        "imageIndex 超出范围，当前图集组共有 " + group.getImages().size() + " 张参考图");
            }
            String resolvedId = group.getImages().get(imageIndex - 1).getId();
            try {
                imageId = Long.parseLong(resolvedId);
            } catch (NumberFormatException e) {
                throw new BizException(HttpStatus.BAD_REQUEST, "参考图ID格式异常: " + resolvedId);
            }
        }

        CastingImageUpdateRequest req = new CastingImageUpdateRequest();
        req.setIsPrimary(true);
        if (args.has("role")) {
            req.setRole(args.string("role"));
        }
        if (args.has("label")) {
            req.setLabel(args.string("label"));
        }
        if (args.has("note")) {
            req.setNote(args.string("note"));
        }
        ctx.validate(req);
        return castingService.updateImage(workId, groupId, imageId, req);
    }

    private StoryboardEpisodeVO saveEpisode(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        Long workId = args.id("workId");
        Long episodeId = args.optionalId("episodeId");
        if (episodeId == null) {
            StoryboardEpisodeSaveRequest req = new StoryboardEpisodeSaveRequest();
            Integer episodeNo = args.optionalInt("episodeNo");
            if (episodeNo == null) {
                throw new IllegalArgumentException("新建分镜集时 episodeNo 不能为空");
            }
            req.setEpisodeNo(episodeNo);
            req.setTitle(args.requiredString("title"));
            req.setChapterIds(args.idList("chapterIds"));
            req.setTimelineEventIds(args.idList("timelineEventIds"));
            req.setAspectRatio(args.has("aspectRatio") ? args.string("aspectRatio") : "9:16");
            req.setTargetDurationSec(args.has("targetDurationSec") ? args.optionalInt("targetDurationSec") : 75);
            req.setHook(args.string("hook"));
            req.setClimax(args.string("climax"));
            req.setCliffhanger(args.string("cliffhanger"));
            ctx.validate(req);
            return storyboardService.createEpisode(workId, req);
        }

        StoryboardEpisodeUpdateRequest req = new StoryboardEpisodeUpdateRequest();
        req.setEpisodeNo(args.optionalInt("episodeNo"));
        req.setTitle(args.string("title"));
        req.setChapterIds(args.idList("chapterIds"));
        req.setTimelineEventIds(args.idList("timelineEventIds"));
        req.setAspectRatio(args.string("aspectRatio"));
        req.setTargetDurationSec(args.optionalInt("targetDurationSec"));
        req.setHook(args.string("hook"));
        req.setClimax(args.string("climax"));
        req.setCliffhanger(args.string("cliffhanger"));
        ctx.validate(req);
        return storyboardService.updateEpisode(workId, episodeId, req);
    }

    private Object saveEpisodeShotsGuarded(ScribeMcpToolArgs args, ScribeMcpToolContext ctx, Long episodeId) {
        Long workId = args.id("workId");
        boolean overwrite = args.bool("overwrite", false);

        if (!overwrite) {
            String targetId = String.valueOf(episodeId);
            StoryboardEpisodeVO existing = storyboardService.listEpisodes(workId).stream()
                    .filter(ep -> targetId.equals(ep.getId()))
                    .findFirst()
                    .orElse(null);
            if (existing != null && existing.getShots() != null && !existing.getShots().isEmpty()) {
                throw new BizException(HttpStatus.CONFLICT,
                        "该分镜集已有 " + existing.getShots().size()
                                + " 个镜头，默认不直接覆盖。请先调 get_drama_context(episodeId=...) 合并后带 overwrite=true 再保存，或使用 save_shot_media 单镜回写。");
            }
        }

        StoryboardShotsSaveRequest req = ctx.convertAndValidate(
                Map.of("shots", args.raw().get("shots")),
                StoryboardShotsSaveRequest.class);
        return storyboardService.saveEpisodeShots(workId, episodeId, req);
    }

    private Map<String, Object> uploadStoryboardMedia(ScribeMcpToolArgs args) {
        Long workId = args.id("workId");
        storyboardService.listEpisodes(workId);

        boolean persist = args.bool("persistToStorage", true);
        ResolvedMedia resolved = resolveMediaInputs(args, workId, persist);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("workId", String.valueOf(workId));
        out.put("imageUrl", resolved.imageUrl());
        out.put("videoUrl", resolved.videoUrl());
        out.put("imageMedia", resolved.imageVo());
        out.put("videoMedia", resolved.videoVo());
        out.put("objectStorageEnabled", mediaStorageService.isObjectStorageEnabled());

        Long episodeId = args.optionalId("episodeId");
        Long shotId = args.optionalId("shotId");
        if (episodeId != null || shotId != null) {
            if (episodeId == null || shotId == null) {
                throw new BizException(HttpStatus.BAD_REQUEST, "自动绑定镜头时必须同时提供 episodeId 与 shotId");
            }
            ShotTakeDTO take = buildTakeDto(args, resolved.imageUrl(), resolved.videoUrl());
            StoryboardShotVO updatedShot = plotService.appendShotTake(
                    workId,
                    episodeId,
                    shotId,
                    take,
                    args.bool("select", true),
                    args.string("nextStatus"));
            out.put("episodeId", String.valueOf(episodeId));
            out.put("shotId", String.valueOf(shotId));
            out.put("shot", updatedShot);
            out.put("multipartUploadPath",
                    "/api/scribe/media/works/" + workId + "/episodes/" + episodeId + "/shots/" + shotId + "/takes/upload");
        } else {
            out.put("multipartUploadPath", "/api/scribe/media/upload");
        }
        return out;
    }

    private ResolvedMedia resolveMediaInputs(ScribeMcpToolArgs args, Long workId, boolean persistRemoteUrl) {
        Long userId = UserContext.getUserId();
        String fileName = args.string("fileName");
        String mimeType = args.string("mimeType");

        String imageUrl = args.string("imageUrl");
        String imageBase64 = args.string("imageBase64");
        String videoUrl = args.string("videoUrl");
        String videoBase64 = args.string("videoBase64");

        ScribeMediaUploadVO imageVo = null;
        ScribeMediaUploadVO videoVo = null;

        if (StringUtils.hasText(imageBase64)) {
            imageVo = mediaStorageService.uploadBase64(
                    imageBase64, fileName, mimeType, "image", userId, workId, "storyboard");
            imageUrl = imageVo.getUrl();
        } else if (StringUtils.hasText(imageUrl) && persistRemoteUrl && isHttpUrl(imageUrl)) {
            imageVo = mediaStorageService.persistRemoteUrl(imageUrl, "image", userId, workId, "storyboard");
            imageUrl = imageVo.getUrl();
        }

        if (StringUtils.hasText(videoBase64)) {
            videoVo = mediaStorageService.uploadBase64(
                    videoBase64, fileName, mimeType, "video", userId, workId, "video");
            videoUrl = videoVo.getUrl();
        } else if (StringUtils.hasText(videoUrl) && persistRemoteUrl && isHttpUrl(videoUrl)) {
            videoVo = mediaStorageService.persistRemoteUrl(videoUrl, "video", userId, workId, "video");
            videoUrl = videoVo.getUrl();
        }

        if (!StringUtils.hasText(imageUrl) && !StringUtils.hasText(videoUrl)) {
            throw new BizException(HttpStatus.BAD_REQUEST,
                    "请至少提供 imageUrl、imageBase64、videoUrl 或 videoBase64 中的一项");
        }
        return new ResolvedMedia(imageUrl, videoUrl, imageVo, videoVo);
    }

    private static ShotTakeDTO buildTakeDto(ScribeMcpToolArgs args, String imageUrl, String videoUrl) {
        ShotTakeDTO take = new ShotTakeDTO();
        take.setLabel(args.string("label"));
        String explicitKind = args.string("kind");
        if (!StringUtils.hasText(explicitKind)) {
            explicitKind = StringUtils.hasText(videoUrl) ? "video" : "keyframe";
        }
        take.setKind(explicitKind);
        take.setImageUrl(imageUrl);
        take.setVideoUrl(videoUrl);
        take.setModel(args.string("model"));
        take.setSeed(args.string("seed"));
        take.setNote(args.string("note"));
        return take;
    }

    private static boolean isHttpUrl(String value) {
        String lower = value.trim().toLowerCase();
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    private record ResolvedMedia(
            String imageUrl,
            String videoUrl,
            ScribeMediaUploadVO imageVo,
            ScribeMediaUploadVO videoVo
    ) {
    }
}
