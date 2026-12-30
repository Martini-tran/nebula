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
                .string("url", "图片URL或对象存储地址")
                .oneOf("role", "参考图视角", "front", "turnaround", "full_body", "profile",
                        "expression", "action", "establishing", "lighting", "detail", "other")
                .string("label", "图片标题")
                .string("note", "用途备注")
                .bool("isPrimary", "是否设为主参考图")
                .string("fileName", "原始文件名")
                .integer("width", "宽度（像素）", 1, 20000)
                .integer("height", "高度（像素）", 1, 20000)
                .required("url", "role");

        ScribeMcpInputSchema shotBindingSchema = ScribeMcpInputSchema.object()
                .id("characterId", "出场角色设定条目ID")
                .string("groupId", "可选指定定妆图集组ID")
                .required("characterId");

        ScribeMcpInputSchema shotTakeSchema = ScribeMcpInputSchema.object()
                .string("id", "版本ID（留空自动生成）")
                .string("label", "版本名称")
                .oneOf("kind", "素材类型", "keyframe", "video")
                .string("imageUrl", "首帧或封面图片URL")
                .string("videoUrl", "视频地址")
                .string("model", "生成模型名称")
                .string("seed", "随机种子")
                .string("note", "评审备注")
                .bool("selected", "是否选定入片")
                .string("createTime", "创建时间字符串")
                .required("imageUrl");

        ScribeMcpInputSchema shotVideoConfigSchema = ScribeMcpInputSchema.object()
                .oneOf("mode", "视频生成模式：i2v 纯首帧 / first_last_frame 首尾帧控速 / v2v_depth_control 3D深度图强控",
                        "i2v", "first_last_frame", "v2v_depth_control")
                .oneOf("speed", "运动速度档位：very_slow 极慢 / slow 慢速(推荐) / normal 正常",
                        "very_slow", "slow", "normal")
                .number("motionStrength", "运动幅度（0.1~1.0，越低越稳，默认 0.35）", 0.1, 1.0)
                .number("imageFidelity", "原图忠实度（0.1~1.0，越高越贴首帧，默认 0.85）", 0.1, 1.0)
                .oneOf("promptLang", "视频提示词语言路由：auto（欧美主角自动切英文）/ zh / en",
                        "auto", "zh", "en")
                .string("stabilityAnchor", "可选：极短身份或空间防穿帮锁词，如 the same European man / 车轮始终紧贴轨道上方")
                .bool("attachCastingRefs", "是否自动透传本镜绑定角色定妆正脸作为主体参考，默认 true");

        ScribeMcpInputSchema shotItemSchema = ScribeMcpInputSchema.object()
                .string("id", "已有镜头传原数字ID，新建镜头可留空")
                .integer("durationSec", "单镜时长（秒）", 1, 120)
                .oneOf("shotSize", "景别", "extreme_closeup", "closeup", "medium_close", "medium", "full", "wide")
                .oneOf("cameraMove", "运镜", "static", "push_in", "pull_out", "pan", "follow", "orbit", "handheld")
                .oneOf("cameraAngle", "机位", "eye", "low", "high", "ots", "dutch")
                .oneOf("continuity", "续接方式", "cut", "carry_tail", "shot_reverse", "j_cut", "l_cut")
                .string("transitionNote", "转场或轴线提醒")
                .id("sourceChapterId", "原文锚点章节ID")
                .integers("sourceParagraphs", "对应正文段落序号列表（1-indexed）")
                .string("sourceQuote", "原文摘录快照")
                .id("timelineEventId", "关联时间线事件ID")
                .oneOf("beatType", "剧情节拍", "hook", "setup", "conflict", "twist", "climax", "cliffhanger")
                .integer("tension", "情绪/冲突张力（1~5）", 1, 5)
                .arrayOfObjects("characterBindings", "出场角色与造型组绑定", shotBindingSchema)
                .id("locationId", "绑定场景设定ID")
                .string("locationGroupId", "绑定场景定妆图集组ID")
                .ids("itemIds", "绑定关键道具设定ID列表")
                .string("visualAction", "画面动作与构图描述")
                .string("dialogue", "角色台词/独白")
                .id("speakerId", "说话角色设定ID")
                .oneOf("voiceMode", "口型驱动模式", "lipsync", "vo", "os", "silent")
                .string("sfx", "音效与BGM提示")
                .string("imagePrompt", "单镜首帧生图提示词（专用于生图/精修首帧，融合定妆外貌、场景材质与画风圣经）")
                .string("videoPrompt", "单镜图生视频提示词（I2V 动静分离：仅描述单动作、微物理、运镜与防变形护栏，禁止重抄静态外貌与画风）")
                .nestedObject("videoConfig", "单镜生视频控速与防漂移配置", shotVideoConfigSchema)
                .oneOf("status", "出片状态", "draft", "keyframe_ready", "video_ready", "approved")
                .arrayOfObjects("takes", "抽卡版本池", shotTakeSchema)
                .required("visualAction");

        ScribeMcpInputSchema releaseItemSchema = ScribeMcpInputSchema.object()
                .oneOf("platform", "发行平台", "hongguo", "douyin", "wechat_channels", "kuaishou", "bilibili", "overseas")
                .oneOf("status", "发布状态", "unscheduled", "reviewing", "scheduled", "published", "rejected")
                .string("customTitle", "平台定制爆点标题")
                .strings("hashtags", "平台话题标签")
                .string("publishAt", "计划/实际发布时间（YYYY-MM-DD HH:mm）")
                .string("publishUrl", "上线链接或平台剧集ID")
                .string("reviewNote", "审核意见或投流备注")
                .integer("views", "累计播放量", 0, Integer.MAX_VALUE)
                .number("completionRate", "完播率（%）", 0, 100)
                .required("platform", "status");

        return List.of(
                new ScribeMcpToolSpec(
                        "get_drama_context",
                        "获取短剧剧集概览、发行状态或单集制片包（支持多模态审图）",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "统一的短剧只读聚合入口："
                                + "1) 不传 episodeId：返回全部分镜集概览（可传 includeShots=true 附带镜头）及作品/各集发行状态（includeDistribution 默认 true）；"
                                + "2) 传入 episodeId：返回该集完整制片包（有序镜头、带精确 1-indexed 段落号的原文、时间线、引用设定与定妆参考图组、画风圣经、音色、逐镜提示词体检与平台过审策略列表）；"
                                + "3) 传入 episodeId + includePreview=true：额外以 MCP ImageContent 返回压缩 JPEG 首帧缩略图供多模态 AI 亲眼审图，随后可调 save_shot_media(action='select_take') 切换主图。",
                        "审图模式下建议搭配 shotId 指定单镜对比全部 Take，单次最多附带 12 张缩略图。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("episodeId", "可选：分镜集ID（不传返回全剧列表与发行概览，传入返回该集完整制片包）")
                                .bool("includeShots", "未传 episodeId 时有效：是否附带每集完整镜头列表，默认 false")
                                .bool("includeDistribution", "未传 episodeId 时有效：是否附带作品与各集发行状态，默认 true")
                                .bool("includePreview", "传入 episodeId 时有效：是否以 MCP ImageContent 返回压缩首帧缩略图供多模态审图，默认 false")
                                .id("shotId", "传入 episodeId 且 includePreview=true 时可选：仅预览指定镜头ID（默认展开该镜头全部 Take 供对比）")
                                .bool("allTakes", "includePreview=true 时是否返回每个镜头的全部 Take（指定 shotId 默认 true，整集默认 false）")
                                .integer("maxPreviewImages", "includePreview=true 时最多返回的缩略图张数（1~12，默认 6）", 1, MAX_PREVIEW_IMAGES_LIMIT)
                                .integer("maxEdge", "缩略图最长边像素（256~768，默认 512）", 256, 768)
                                .required("workId")
                                .build(),
                        args -> getDramaContext(args, ctx)),

                new ScribeMcpToolSpec(
                        "list_casting_groups",
                        "列出视觉定妆图集组（支持多模态审图）",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "获取作品下的人物/场景/道具多图定妆组及组内参考图，可按设定条目 characterId 或图集组 groupId 筛选。"
                                + "传入 includePreview=true 时，会额外以 MCP ImageContent 返回压缩后的低体积 JPEG 缩略图，供多模态 AI 亲眼评审定妆照并调用 save_casting(action='set_primary_image') 选定主参考图。",
                        "只读查询接口；审图模式下建议搭配 characterId 或 groupId 聚焦单个角色/造型组，默认最多返回 6 张缩略图（上限 12 张）。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("characterId", "可选资产设定条目ID")
                                .id("groupId", "可选指定单个定妆图集组ID（配合 includePreview=true 精准审图）")
                                .bool("includePreview", "是否以 MCP ImageContent 返回压缩参考图缩略图供多模态 AI 审图，默认 false")
                                .integer("maxPreviewImages", "includePreview=true 时最多返回的缩略图张数（1~12，默认 6）", 1, MAX_PREVIEW_IMAGES_LIMIT)
                                .integer("maxEdge", "缩略图最长边像素（256~768，默认 512）", 256, 768)
                                .required("workId")
                                .build(),
                        args -> listCastingGroups(args, ctx)),

                new ScribeMcpToolSpec(
                        "save_casting",
                        "管理画风圣经、角色音色与视觉定妆组",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "统一的视觉定妆与声音配置写入工具，按 action 执行不同操作："
                                + "1) style_bible：保存全剧画风圣经（style/aspectRatio/paletteNote/cameraLanguage/stylePrompt/negativePrompt）；"
                                + "2) voice：保存角色音色档案（characterId/voiceTone/speakingRate/emotionStyle/ttsVoiceId/sampleNote）；"
                                + "3) group：新建或局部更新定妆图集组（不传 groupId 为新建，传入为更新；锁定为 locked 前组内须至少有 1 张图）；"
                                + "4) add_images：向指定 groupId 批量追加外部参考图 URL（items）；"
                                + "5) set_primary_image：将 groupId 内某张已有参考图设为主参考图（传 imageId 或 1-indexed imageIndex）。",
                        "需要调用站内 AI 直接生定妆图请使用 generate_casting_image，无需手动调 add_images。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .oneOf("action", "操作类型", "style_bible", "voice", "group", "add_images", "set_primary_image")
                                .id("groupId", "定妆组ID（group 更新 / add_images / set_primary_image 时使用）")
                                .id("characterId", "资产设定条目ID（voice 必填 / group 新建必填）")
                                .string("name", "group 新建必填：图集组名称")
                                .string("description", "group 可选：造型/服化道/空间光线说明")
                                .string("episodeScope", "group 可选：适用剧集范围，如第 1-12 集")
                                .string("style", "style_bible 必填 / group 可选：画风编码，如 cinematic_ancient")
                                .string("aspectRatio", "style_bible 必填 / group 可选：画幅，如 9:16")
                                .string("paletteNote", "style_bible 可选：色彩与光影基调")
                                .string("cameraLanguage", "style_bible 可选：统一镜头质感描述")
                                .string("stylePrompt", "style_bible 可选：全局正向画风词缀")
                                .string("visualPrompt", "group 可选：定妆组一致性正向提示词")
                                .string("negativePrompt", "style_bible / group 可选：负向排除词")
                                .bool("isDefault", "group 可选：是否设为该资产默认出片组")
                                .oneOf("status", "group 可选：定妆状态", "draft", "locked")
                                .string("voiceTone", "voice 必填：声线人设定位")
                                .number("speakingRate", "voice 可选：基准语速（字/秒，默认 4.5）", 1.5, 10.0)
                                .string("emotionStyle", "voice 可选：情绪演艺基调")
                                .string("ttsVoiceId", "voice 可选：外部 TTS / 克隆音色ID")
                                .string("sampleNote", "voice 可选：配音与音效搭配备注")
                                .arrayOfObjects("items", "add_images 必填：待追加参考图列表", imageAddItemSchema)
                                .id("imageId", "set_primary_image 可选：目标参考图ID（与 imageIndex 二选一）")
                                .integer("imageIndex", "set_primary_image 可选：组内图片序号（1-indexed）", 1, 200)
                                .oneOf("role", "set_primary_image 可选：同步修改视角", "front", "turnaround", "full_body", "profile",
                                        "expression", "action", "establishing", "lighting", "detail", "other")
                                .string("label", "set_primary_image 可选：同步修改图片标题")
                                .string("note", "set_primary_image 可选：同步修改用途备注")
                                .required("workId", "action")
                                .build(),
                        args -> saveCasting(args, ctx)),

                new ScribeMcpToolSpec(
                        "save_episode",
                        "保存分镜集骨架、整集镜头或单镜提示词",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "统一的分镜编导写入工具，自动按入参路由三种模式："
                                + "1) 单镜精准改词：传 episodeId + shotId（以及 imagePrompt / videoPrompt / videoConfig 任意组合），仅局部更新该镜头提示词与控速配置，保留历史 Takes；"
                                + "2) 整集保存镜头：传 episodeId + shots 数组，整集保存有序镜头（该集已有镜头时默认拒绝静默覆盖，需合并后显式传 overwrite=true）；"
                                + "3) 剧集骨架新建/更新：不传 episodeId 为新建分镜集（需 episodeNo/title，可顺带传 shots 一步保存），传入 episodeId 且未传 shotId 时局部更新集号、标题、来源章节与钩子/爆点/卡点。",
                        "规范：imagePrompt 含定妆外貌/材质/画风圣经；videoPrompt 严格动静分离仅写单动作/微物理/单运镜/护栏。单镜回写生成结果请用 save_shot_media。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("episodeId", "分镜集ID（不传为新建分镜集；更新骨架、保存镜头或单镜改词时必填）")
                                .integer("episodeNo", "新建分镜集必填：剧集编号（第 N 集）", 1, 9999)
                                .string("title", "单集标题（新建必填）")
                                .ids("chapterIds", "改编来源章节ID列表")
                                .ids("timelineEventIds", "推进的时间线事件ID列表")
                                .string("aspectRatio", "目标画幅，默认 9:16")
                                .integer("targetDurationSec", "目标集长（秒），默认 75", 10, 1800)
                                .string("hook", "开篇黄金钩子")
                                .string("climax", "本集核心爆点")
                                .string("cliffhanger", "集尾悬念卡点")
                                .bool("overwrite", "整集保存 shots 时：该集已有镜头是否确认覆盖保存，默认 false")
                                .arrayOfObjects("shots", "整集完整有序镜头列表", shotItemSchema)
                                .id("shotId", "单镜改词模式必填：目标镜头ID（配合 imagePrompt/videoPrompt/videoConfig 使用）")
                                .string("imagePrompt", "单镜改词模式可选：首帧生图提示词")
                                .string("videoPrompt", "单镜改词模式可选：I2V 动静分离图生视频提示词")
                                .nestedObject("videoConfig", "单镜改词模式可选：控速与防漂移配置（按非空字段增量合并）", shotVideoConfigSchema)
                                .required("workId")
                                .build(),
                        args -> saveEpisodeUnified(args, ctx)),

                new ScribeMcpToolSpec(
                        "save_shot_media",
                        "上传/回写分镜首帧与视频 Take 或切换镜头主图",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "统一的分镜媒体资产与 Takes 池管理工具："
                                + "1) action=upload_or_append（默认）：将首帧图或视频片段通过 Base64/DataURI（≤15MB）上传或外部 URL 永久转存至 MinIO（persistToStorage 默认 true），若同时传入 episodeId+shotId 自动追加为该镜头 Take 并推进镜头状态（传视频且省略 imageUrl 时自动继承现有首帧作封面）；"
                                + "2) action=select_take：在指定镜头 Takes 池中按 takeId 或 1-indexed takeIndex 切换当前入片主版本（selected=true），无需重传素材。",
                        "超过 15MB 的本地高清 MP4/WebM/MOV 视频请凭相同 apikey 请求头走流式表单接口 POST /api/scribe/media/works/{workId}/episodes/{episodeId}/shots/{shotId}/takes/upload（最大 100MB）。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .oneOf("action", "操作类型：upload_or_append 上传/追加 Take（默认）/ select_take 切换已有主图",
                                        "upload_or_append", "select_take")
                                .id("episodeId", "分镜集ID（绑定镜头或 select_take 时必填）")
                                .id("shotId", "目标镜头ID（绑定镜头或 select_take 时必填）")
                                .string("takeId", "select_take 可选：目标 Take ID（与 takeIndex 二选一，优先使用）")
                                .integer("takeIndex", "select_take 可选：目标 Take 序号（1-indexed）", 1, 200)
                                .oneOf("kind", "upload_or_append 可选：keyframe 首帧图 / video 视频片段（留空自动识别）", "keyframe", "video")
                                .string("imageUrl", "首帧或视频封面图 URL")
                                .string("imageBase64", "本地首帧/封面图 Base64 或 DataURI（≤15MB，自动上传 MinIO）")
                                .string("videoUrl", "外部视频 URL（如可灵/即梦/Runway 临时直链，默认自动转存至 MinIO 防过期）")
                                .string("videoBase64", "本地短视频 Base64 或 DataURI（≤15MB，自动上传 MinIO）")
                                .string("fileName", "可选原始文件名（如 ep01_s01.mp4）")
                                .string("mimeType", "可选 MIME 类型（如 video/mp4、image/jpeg）")
                                .bool("persistToStorage", "对外部 http(s) URL 是否下载并永久转存至站内 MinIO，默认 true")
                                .string("label", "可选 Take 名称，如：Take 02 · Kling 2.1")
                                .string("model", "可选生成模型名称")
                                .string("seed", "可选随机种子")
                                .string("note", "可选生成参数或评审备注")
                                .bool("select", "追加 Take 时是否设为当前选定入片，默认 true")
                                .oneOf("nextStatus", "可选指定更新后的镜头状态",
                                        "draft", "keyframe_ready", "video_ready", "approved")
                                .required("workId")
                                .build(),
                        this::saveShotMedia),

                new ScribeMcpToolSpec(
                        "save_distribution",
                        "保存作品发行总配置或单集多平台排期",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "统一的短剧发行配置写入工具："
                                + "1) 不传 episodeId：保存作品级发行总配置（enabledPlatforms/monetizationModel/freeEpisodeLimit/plannedTotalEpisodes 等）；"
                                + "2) 传入 episodeId：保存该分镜集的制片阶段、付费解锁策略、9:16 封面文案及各平台发布排期记录（releases）。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("episodeId", "可选：分镜集ID（不传为保存作品级发行配置，传入为保存单集排期）")
                                .strings("enabledPlatforms", "作品级必填：启用平台列表（hongguo/douyin/wechat_channels/kuaishou/bilibili/overseas）")
                                .oneOf("monetizationModel", "作品级必填：变现模式", "free_ad", "freemium_paywall", "platform_buyout")
                                .integer("freeEpisodeLimit", "作品级必填：前 N 集免费试看上限", 0, 9999)
                                .string("filingNumber", "作品级可选：微短剧备案号或上线登记号")
                                .string("promoTagline", "作品级可选：宣发一句话核心卖点")
                                .strings("defaultHashtags", "作品级可选：默认通用话题标签")
                                .integer("plannedTotalEpisodes", "作品级必填：计划全剧总集数", 1, 9999)
                                .oneOf("stage", "单集级必填：制片阶段", "planning", "storyboarding", "producing", "editing", "ready", "published")
                                .oneOf("accessType", "单集级必填：解锁策略", "free", "ad_unlock", "paid")
                                .date("plannedReleaseDate", "单集级可选：计划交付/上线日期")
                                .string("coverUrl", "单集级可选：9:16 竖版封面图 URL")
                                .string("coverTitle", "单集级可选：封面主标题花字文案")
                                .string("producerNote", "单集级可选：制片备注")
                                .arrayOfObjects("releases", "单集级必填：各平台发布记录列表", releaseItemSchema)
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
