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
import com.nebula.scribe.vo.ChapterDetailVO;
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
 * 短剧视觉定妆、分镜台与多平台发行 MCP 工具提供者
 * 1. 提供单集制片聚合包（{@code get_episode_pack}）与定妆图集组列表（{@code list_casting_groups}），支持 {@code includePreview=true} 返回压缩缩略图供多模态 AI 审图
 * 2. 提供定妆参考图回写与主图切换、分镜拆解（带 {@code overwrite} 防覆盖）、单镜抽卡版本回写/切主图及多平台发行排期更新能力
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

    /**
     * 视觉定妆、画风圣经与音色服务
     */
    private final ScribeCastingService castingService;

    /**
     * 短剧分镜台服务
     */
    private final ScribeStoryboardService storyboardService;

    /**
     * 剧集生命周期与多平台发行服务
     */
    private final ScribeDistributionService distributionService;

    /**
     * 可选提示词模板服务（用于向 get_episode_pack 动态注入最新 scribe.video.policy.* 过审策略选项）
     */
    @Autowired(required = false)
    private ScribePromptService promptService;

    /**
     * 可选设定库服务（用于向 get_episode_pack 注入绑定角色/场景/道具的完整设定详情，防止大模型仅凭 ID 误判人种与外观）
     */
    @Autowired(required = false)
    private ScribeLoreService loreService;

    /**
     * 章节服务（组装单集制片包中的来源章节正文）
     */
    private final ScribeChapterService chapterService;

    /**
     * 时间线服务（组装单集制片包中的关联时间线事件）
     */
    private final ScribeTimelineService timelineService;

    /**
     * 复合回写事务服务（单镜抽卡版本精准回写）
     */
    private final ScribeMcpPlotService plotService;

    /**
     * 媒体对象存储服务（支持 MCP 上传分镜图片/短视频及外链永久转存 MinIO）
     */
    private final ScribeMediaStorageService mediaStorageService;

    /**
     * MCP 多模态缩略图生成服务（供 includePreview=true 返回低体积 JPEG 缩略图）
     */
    private final ScribeMcpImagePreviewService imagePreviewService;

    /**
     * 构造短剧制片域 MCP 工具提供者（Spring 自动装配入口）
     *
     * @param castingService      视觉定妆服务
     * @param storyboardService   分镜台服务
     * @param distributionService 多平台发行服务
     * @param chapterService      章节服务
     * @param timelineService     时间线服务
     * @param plotService         复合回写事务服务
     * @param mediaStorageService 媒体对象存储服务
     * @param imagePreviewService 多模态缩略图服务
     */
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

    /**
     * 兼容构造器（默认启用离线缩略图服务，便于单元测试实例化）
     *
     * @param castingService      视觉定妆服务
     * @param storyboardService   分镜台服务
     * @param distributionService 多平台发行服务
     * @param chapterService      章节服务
     * @param timelineService     时间线服务
     * @param plotService         复合回写事务服务
     * @param mediaStorageService 媒体对象存储服务
     */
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

    /**
     * 返回分组唯一标识
     *
     * @return 分组标识
     */
    @Override
    public String groupId() {
        return "drama";
    }

    /**
     * 返回分组展示名称
     *
     * @return 分组名称
     */
    @Override
    public String groupName() {
        return "短剧定妆、分镜与发行";
    }

    /**
     * 返回分组用途描述
     *
     * @return 分组说明
     */
    @Override
    public String groupDescription() {
        return "打通视觉定妆图集组、全剧画风圣经、角色音色、分镜拆解、AI 生图/生视频单镜回写与多平台短剧发行矩阵。";
    }

    /**
     * 返回分组排序优先级
     *
     * @return 排序值
     */
    @Override
    public int order() {
        return 40;
    }

    /**
     * 注册短剧制片域全部 MCP 工具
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
                .nestedObject("videoConfig", "单镜生视频控速与防漂移配置（mode/speed/motionStrength/imageFidelity/promptLang/stabilityAnchor）", shotVideoConfigSchema)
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
                        "get_episode_pack",
                        "获取单集制片聚合包（支持多模态审图）",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "一次获取指定分镜集、全部有序镜头、关联小说章节正文、关联时间线事件、关联定妆参考图组、全剧画风圣经与角色音色。"
                                + "传入 includePreview=true 时，会额外以 MCP ImageContent 返回压缩后的低体积 JPEG 首帧缩略图（默认长边 512px），"
                                + "让多模态 AI 亲眼对比各镜或多版 Take 画面质量（如构图/人物一致性/手指瑕疵），并直接调用 select_shot_take 选定主图。",
                        "只读聚合接口；审图模式下建议搭配 shotId 指定单镜对比全部 Take，单次最多附带 12 张缩略图以节省上下文。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("episodeId", "分镜集ID")
                                .bool("includePreview", "是否以 MCP ImageContent 返回压缩首帧缩略图供多模态 AI 审图，默认 false")
                                .id("shotId", "可选：仅预览指定镜头ID的缩略图（传该参数且 includePreview=true 时默认展开该镜头全部 Take 供对比）")
                                .bool("allTakes", "includePreview=true 时是否返回每个镜头的全部 Take（未传时：指定 shotId 默认 true，整集默认 false 仅看每镜当前主图）")
                                .integer("maxPreviewImages", "includePreview=true 时最多返回的缩略图张数（1~12，默认 6）", 1, MAX_PREVIEW_IMAGES_LIMIT)
                                .integer("maxEdge", "缩略图最长边像素（256~768，默认 512）", 256, 768)
                                .required("workId", "episodeId")
                                .build(),
                        args -> getEpisodePack(args, ctx)),

                new ScribeMcpToolSpec(
                        "list_casting_groups",
                        "列出视觉定妆图集组（支持多模态审图）",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "获取作品下的人物/场景/道具多图定妆组及组内参考图，可按设定条目 characterId 或图集组 groupId 筛选。"
                                + "传入 includePreview=true 时，会额外以 MCP ImageContent 返回压缩后的低体积 JPEG 缩略图，供多模态 AI 亲眼评审定妆照并调用 set_casting_primary_image 选定主参考图。",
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
                        "list_episodes",
                        "列出全部分镜集",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "获取作品下全部分镜集概览（集号、标题、关联章节、三段骨架、镜头数、总时长与目标时长）。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .bool("includeShots", "是否附带每集完整镜头列表，默认 false（省上下文）")
                                .required("workId")
                                .build(),
                        this::listEpisodes),

                new ScribeMcpToolSpec(
                        "get_distribution",
                        "获取作品与各集发行状态",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "一次返回作品级发行总配置（目标平台、免费集数、备案号）以及全部单集的制片阶段与各平台发布复盘状态。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .required("workId")
                                .build(),
                        args -> {
                            Long workId = args.id("workId");
                            Map<String, Object> result = new LinkedHashMap<>();
                            result.put("workId", String.valueOf(workId));
                            result.put("config", distributionService.getConfig(workId));
                            result.put("episodes", distributionService.listEpisodeDistributions(workId));
                            return result;
                        }),

                new ScribeMcpToolSpec(
                        "save_style_bible",
                        "保存全剧画风圣经",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "保存作品的统一短剧视觉画风、目标画幅、色彩光影基调、镜头质感与全局正/负向画风提示词。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .string("style", "画风编码，如 cinematic_ancient / cyber_noir")
                                .string("aspectRatio", "画幅，如 9:16 / 16:9")
                                .string("paletteNote", "色彩与光影基调")
                                .string("cameraLanguage", "统一镜头质感描述")
                                .string("stylePrompt", "全局正向画风词缀")
                                .string("negativePrompt", "全局负向排除词")
                                .required("workId", "style", "aspectRatio")
                                .build(),
                        args -> {
                            WorkStyleBibleSaveRequest req = new WorkStyleBibleSaveRequest();
                            req.setStyle(args.requiredString("style"));
                            req.setAspectRatio(args.requiredString("aspectRatio"));
                            req.setPaletteNote(args.string("paletteNote"));
                            req.setCameraLanguage(args.string("cameraLanguage"));
                            req.setStylePrompt(args.string("stylePrompt"));
                            req.setNegativePrompt(args.string("negativePrompt"));
                            ctx.validate(req);
                            return castingService.saveStyleBible(args.id("workId"), req);
                        }),

                new ScribeMcpToolSpec(
                        "save_character_voice",
                        "保存角色音色档案",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "配置指定角色的声线人设、基准语速（字/秒，供分镜台台词超时体检）、情绪基调与外部 TTS 音色ID。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("characterId", "角色设定条目ID")
                                .string("voiceTone", "声线人设定位")
                                .number("speakingRate", "基准语速（字/秒，默认 4.5）", 1.5, 10.0)
                                .string("emotionStyle", "情绪演艺基调")
                                .string("ttsVoiceId", "外部 TTS / 克隆音色ID")
                                .string("sampleNote", "配音与音效搭配备注")
                                .required("workId", "characterId", "voiceTone")
                                .build(),
                        args -> {
                            CharacterVoiceSaveRequest req = new CharacterVoiceSaveRequest();
                            req.setVoiceTone(args.requiredString("voiceTone"));
                            req.setSpeakingRate(args.optionalDecimal("speakingRate"));
                            req.setEmotionStyle(args.string("emotionStyle"));
                            req.setTtsVoiceId(args.string("ttsVoiceId"));
                            req.setSampleNote(args.string("sampleNote"));
                            ctx.validate(req);
                            return castingService.saveVoice(args.id("workId"), args.id("characterId"), req);
                        }),

                new ScribeMcpToolSpec(
                        "save_casting_group",
                        "新建或更新视觉定妆组",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "不传 groupId 时为人物/场景/道具新建一个多图定妆造型组；传入 groupId 时局部更新提示词、状态或默认标记。",
                        "锁定为 locked 前须确保组内至少存在 1 张参考图。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("groupId", "定妆组ID（不传为新建，传入为更新）")
                                .id("characterId", "关联资产设定条目ID（新建时必填）")
                                .string("name", "图集组名称（新建时必填）")
                                .string("description", "造型/服化道/空间光线说明")
                                .string("episodeScope", "适用剧集范围，如：第 1-12 集")
                                .string("style", "短剧视觉画风（新建时默认 cinematic_ancient）")
                                .string("aspectRatio", "目标画幅（新建时默认 9:16）")
                                .string("visualPrompt", "一致性正向提示词")
                                .string("negativePrompt", "负向排除提示词")
                                .bool("isDefault", "是否设为该资产默认出片组")
                                .oneOf("status", "定妆状态", "draft", "locked")
                                .required("workId")
                                .build(),
                        args -> saveCastingGroup(args, ctx)),

                new ScribeMcpToolSpec(
                        "add_casting_images",
                        "批量回写定妆参考图",
                        ScribeMcpToolKind.ADD,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "向指定视觉定妆图集组批量追加一张或多张参考图 URL（适用于本地或云端生图 Agent 生成角色三视图/表情图后回写）。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("groupId", "目标定妆图集组ID")
                                .arrayOfObjects("items", "待追加参考图列表", imageAddItemSchema)
                                .required("workId", "groupId", "items")
                                .build(),
                        args -> {
                            CastingImagesBatchAddRequest req = ctx.convertAndValidate(
                                    Map.of("items", args.raw().get("items")),
                                    CastingImagesBatchAddRequest.class);
                            return castingService.addImages(args.id("workId"), args.id("groupId"), req);
                        }),

                new ScribeMcpToolSpec(
                        "set_casting_primary_image",
                        "切换定妆组主参考图（设为主图）",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "将指定视觉定妆图集组内某张已有参考图设为本组主参考图（isPrimary=true），支持传 imageId 或组内序号 imageIndex（从 1 开始），并可选同步修改视角、标题或备注。",
                        "切换后组内其余图片自动取消主参考图标记，无需重新上传图片。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("groupId", "目标定妆图集组ID")
                                .id("imageId", "目标参考图ID（与 imageIndex 二选一，优先使用）")
                                .integer("imageIndex", "可选：目标参考图在组内的序号（1-indexed，未传 imageId 时生效）", 1, 200)
                                .oneOf("role", "可选：同步修改参考图视角", "front", "turnaround", "full_body", "profile",
                                        "expression", "action", "establishing", "lighting", "detail", "other")
                                .string("label", "可选：同步修改图片标题")
                                .string("note", "可选：同步修改用途备注")
                                .required("workId", "groupId")
                                .build(),
                        args -> setCastingPrimaryImage(args, ctx)),

                new ScribeMcpToolSpec(
                        "save_episode",
                        "新建或更新分镜集骨架",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "不传 episodeId 时新建短剧分镜集；传入 episodeId 时局部更新集号、标题、改编来源章节、时间线与钩子/爆点/卡点。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("episodeId", "分镜集ID（不传为新建，传入为更新）")
                                .integer("episodeNo", "剧集编号（第 N 集）", 1, 9999)
                                .string("title", "单集标题")
                                .ids("chapterIds", "改编来源章节ID列表")
                                .ids("timelineEventIds", "推进的时间线事件ID列表")
                                .string("aspectRatio", "目标画幅，默认 9:16")
                                .integer("targetDurationSec", "目标集长（秒），默认 75", 10, 1800)
                                .string("hook", "开篇黄金钩子")
                                .string("climax", "本集核心爆点")
                                .string("cliffhanger", "集尾悬念卡点")
                                .required("workId")
                                .build(),
                        args -> saveEpisode(args, ctx)),

                new ScribeMcpToolSpec(
                        "save_episode_shots",
                        "整集保存分镜镜头列表",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "按有序数组整集保存分镜镜头，支持区分首帧生图提示词（imagePrompt）、动静分离图生视频提示词（videoPrompt）与控速防漂移配置（videoConfig）。若该分镜集已有镜头，默认不覆盖并返回已有镜头摘要，必须合并后显式传 overwrite=true 才覆盖。",
                        "防误覆盖保护：已有镜头时须传 overwrite=true；单镜仅修改提示词请优先用 update_shot_prompts，单镜回写生成结果请优先用 append_shot_take。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("episodeId", "分镜集ID")
                                .bool("overwrite", "该集已有镜头时是否确认覆盖保存，默认 false")
                                .arrayOfObjects("shots", "完整有序镜头列表", shotItemSchema)
                                .required("workId", "episodeId", "shots")
                                .build(),
                        args -> saveEpisodeShotsGuarded(args, ctx)),

                new ScribeMcpToolSpec(
                        "update_shot_prompts",
                        "单镜精准更新生图词、视频词与控速防漂移配置",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "仅更新指定分镜镜头的首帧生图提示词（imagePrompt）、I2V 动静分离图生视频提示词（videoPrompt）或控速防漂移配置（videoConfig），未传入的字段及历史抽卡 Takes 自动保留，无需整集覆写。",
                        "推荐规范：imagePrompt 含定妆外貌/场景材质/画风圣经；videoPrompt 仅写单动作/微物理/单运镜/防变形护栏（欧美主角建议写英文并设 videoConfig.promptLang='en'）。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("episodeId", "分镜集ID")
                                .id("shotId", "目标镜头ID")
                                .string("imagePrompt", "可选：首帧生图提示词（专用于生首帧/精修改图）")
                                .string("videoPrompt", "可选：图生视频提示词（I2V 动静分离，严禁重抄静态外貌与画风）")
                                .nestedObject("videoConfig", "可选：控速与防漂移配置（按非空字段增量合并）", shotVideoConfigSchema)
                                .required("workId", "episodeId", "shotId")
                                .build(),
                        args -> {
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
                            return plotService.updateShotPrompts(
                                    args.id("workId"),
                                    args.id("episodeId"),
                                    args.id("shotId"),
                                    imagePrompt,
                                    videoPrompt,
                                    videoConfig);
                        }),

                new ScribeMcpToolSpec(
                        "append_shot_take",
                        "单镜回写首帧或视频 Take",
                        ScribeMcpToolKind.ADD,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "向指定分镜集的单个镜头精准追加一条首帧图或视频生成结果（Take），支持直接传 URL、外链永久转存（persistToStorage=true）或 Base64/DataURI 上传到 MinIO，无需重写整集。",
                        "非破坏性追加，保留历史抽卡版本；传视频时若省略 imageUrl 将自动复用该镜头现有首帧作为视频封面。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("episodeId", "分镜集ID")
                                .id("shotId", "目标镜头ID")
                                .string("label", "版本名称，如：Take 02 · Kling 1.6")
                                .oneOf("kind", "素材类型：keyframe 首帧图 / video 视频片段（留空按入参自动识别）", "keyframe", "video")
                                .string("imageUrl", "首帧或视频封面图 URL（视频模式可留空自动继承现有首帧）")
                                .string("imageBase64", "可选：本地首帧/封面图 Base64 或 DataURI（最大 15MB，自动上传 MinIO）")
                                .string("videoUrl", "生成视频 URL（kind=video 时填写）")
                                .string("videoBase64", "可选：本地短视频 Base64 或 DataURI（最大 15MB，自动上传 MinIO；大于 15MB 请走 POST /api/scribe/media/works/{workId}/episodes/{episodeId}/shots/{shotId}/takes/upload）")
                                .string("fileName", "可选：Base64 上传时的文件名（如 shot01.mp4 / shot01.png）")
                                .string("mimeType", "可选：Base64 上传时的 MIME 类型（如 image/png、video/mp4）")
                                .bool("persistToStorage", "是否将传入的外部 http(s) 链接下载并永久转存至站内 MinIO，默认 false")
                                .string("model", "生成模型名称")
                                .string("seed", "随机种子")
                                .string("note", "生成参数或评审备注")
                                .bool("select", "是否设为当前入片版本，默认 true")
                                .oneOf("nextStatus", "可选指定更新后的镜头状态（留空则按素材类型自动推进）",
                                        "draft", "keyframe_ready", "video_ready", "approved")
                                .required("workId", "episodeId", "shotId")
                                .build(),
                        this::appendShotTake),

                new ScribeMcpToolSpec(
                        "select_shot_take",
                        "切换分镜镜头主图 / 当前入片版本（Take）",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "在指定分镜镜头的抽卡版本池（Takes）中切换某条已有首帧图或视频为当前入片主版本（selected=true），支持按 takeId 或版本序号 takeIndex（从 1 开始）精准指定，无需重写整集或重传素材。",
                        "切换后该镜头的其余版本自动取消选中，保留所有历史抽卡版本方便随时回退。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("episodeId", "分镜集ID")
                                .id("shotId", "目标镜头ID")
                                .string("takeId", "目标抽卡版本ID（与 takeIndex 二选一，优先使用）")
                                .integer("takeIndex", "目标抽卡版本序号（1-indexed，如 1 表示第 1 版，未传 takeId 时生效）", 1, 200)
                                .oneOf("nextStatus", "可选：同步更新镜头状态（留空保持原状态）",
                                        "draft", "keyframe_ready", "video_ready", "approved")
                                .required("workId", "episodeId", "shotId")
                                .build(),
                        args -> plotService.selectShotTake(
                                args.id("workId"),
                                args.id("episodeId"),
                                args.id("shotId"),
                                args.string("takeId"),
                                args.optionalInt("takeIndex"),
                                args.string("nextStatus"))),

                new ScribeMcpToolSpec(
                        "upload_storyboard_media",
                        "上传分镜图片或视频到对象存储并可选绑定镜头",
                        ScribeMcpToolKind.ADD,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "将分镜首帧图片（JPEG/PNG/WebP/GIF）或生成视频片段（MP4/WebM/MOV）上传至站内 MinIO 对象存储并返回永久直链；支持 Base64/DataURI（≤15MB）或外部临时 URL 永久转存（默认开启）。若同时传入 episodeId 与 shotId，会自动追加为该镜头的新 Take 并推进镜头状态。",
                        "超过 15MB 的本地高清视频请直接用相同 apikey 请求头调用流式接口 POST /api/scribe/media/works/{workId}/episodes/{episodeId}/shots/{shotId}/takes/upload（最大支持 100MB）。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("episodeId", "可选：分镜集ID（与 shotId 同时提供时自动回写镜头 Take）")
                                .id("shotId", "可选：目标镜头ID（与 episodeId 同时提供时自动回写镜头 Take）")
                                .oneOf("mediaKind", "素材大类：image 首帧图 / video 视频片段（留空自动识别）", "image", "video")
                                .string("imageBase64", "图片 Base64 或 DataURI（≤15MB）")
                                .string("videoBase64", "视频 Base64 或 DataURI（≤15MB）")
                                .string("imageUrl", "外部图片 URL（默认自动下载并转存至 MinIO）")
                                .string("videoUrl", "外部视频 URL（如可灵/即梦/Runway 临时直链，默认自动转存至 MinIO 防过期）")
                                .string("fileName", "可选原始文件名（如 ep01_s01.mp4）")
                                .string("mimeType", "可选 MIME 类型（如 video/mp4、image/jpeg）")
                                .bool("persistToStorage", "对外部 http(s) URL 是否转存到站内 MinIO，默认 true")
                                .string("label", "可选：绑定镜头时的 Take 名称")
                                .string("model", "可选：生成模型名称，如 Kling 2.1 / Seedance")
                                .string("seed", "可选：随机种子")
                                .string("note", "可选：版本备注")
                                .bool("select", "绑定镜头时是否设为选定入片，默认 true")
                                .oneOf("nextStatus", "可选显式指定更新后的镜头状态",
                                        "draft", "keyframe_ready", "video_ready", "approved")
                                .required("workId")
                                .build(),
                        this::uploadStoryboardMedia),

                new ScribeMcpToolSpec(
                        "save_distribution_config",
                        "保存作品发行总配置",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "配置作品的目标短剧发行平台矩阵、变现模式、免费试看集数上限、计划总集数、备案号与默认宣发标签。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .strings("enabledPlatforms", "启用平台列表（hongguo/douyin/wechat_channels/kuaishou/bilibili/overseas）")
                                .oneOf("monetizationModel", "变现模式", "free_ad", "freemium_paywall", "platform_buyout")
                                .integer("freeEpisodeLimit", "前 N 集免费试看上限", 0, 9999)
                                .string("filingNumber", "微短剧备案号或上线登记号")
                                .string("promoTagline", "宣发一句话核心卖点")
                                .strings("defaultHashtags", "默认通用话题标签")
                                .integer("plannedTotalEpisodes", "计划全剧总集数", 1, 9999)
                                .required("workId", "enabledPlatforms", "monetizationModel", "freeEpisodeLimit", "plannedTotalEpisodes")
                                .build(),
                        args -> {
                            WorkDistributionConfigSaveRequest req = new WorkDistributionConfigSaveRequest();
                            req.setEnabledPlatforms(args.stringList("enabledPlatforms"));
                            req.setMonetizationModel(args.requiredString("monetizationModel"));
                            req.setFreeEpisodeLimit(args.optionalInt("freeEpisodeLimit"));
                            req.setFilingNumber(args.string("filingNumber"));
                            req.setPromoTagline(args.string("promoTagline"));
                            req.setDefaultHashtags(args.stringList("defaultHashtags"));
                            req.setPlannedTotalEpisodes(args.optionalInt("plannedTotalEpisodes"));
                            ctx.validate(req);
                            return distributionService.saveConfig(args.id("workId"), req);
                        }),

                new ScribeMcpToolSpec(
                        "save_episode_distribution",
                        "保存单集制片进度与多平台排期",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "更新指定分镜集的制片阶段、付费解锁策略、计划上线日期、9:16 竖版封面文案及各平台发布状态与标题标签。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("episodeId", "分镜集ID")
                                .oneOf("stage", "制片阶段", "planning", "storyboarding", "producing", "editing", "ready", "published")
                                .oneOf("accessType", "解锁策略", "free", "ad_unlock", "paid")
                                .date("plannedReleaseDate", "计划交付/上线日期")
                                .string("coverUrl", "9:16 竖版封面图 URL")
                                .string("coverTitle", "封面主标题花字文案")
                                .string("producerNote", "制片备注")
                                .arrayOfObjects("releases", "各平台发布记录列表", releaseItemSchema)
                                .required("workId", "episodeId", "stage", "accessType", "releases")
                                .build(),
                        args -> {
                            Map<String, Object> body = args.pick(List.of(
                                    "stage", "accessType", "plannedReleaseDate",
                                    "coverUrl", "coverTitle", "producerNote", "releases"));
                            EpisodeDistributionSaveRequest req = ctx.convertAndValidate(
                                    body, EpisodeDistributionSaveRequest.class);
                            return distributionService.saveEpisodeDistribution(
                                    args.id("workId"), args.id("episodeId"), req);
                        })
        );
    }

    /**
     * 列出定妆图集组，并在 {@code includePreview=true} 时附带压缩后的多模态审图缩略图
     *
     * @param args 工具入参
     * @param ctx  工具公共上下文
     * @return 普通图集列表或带缩略图的富媒体结果
     */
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
        summary.put("nextActionHint", "审图完成后可直接调用 set_casting_primary_image(workId, groupId, imageId 或 imageIndex) 切换本组主参考图");

        @SuppressWarnings("unchecked")
        Map<String, Object> payload = (Map<String, Object>) sanitizeInlineDataUris(
                ctx.convert(Map.of("groups", groups), Map.class));
        payload.put("previewSummary", summary);

        log.info("MCP list_casting_groups 审图预览完成, workId={}, groupCount={}, returnedImages={}, skippedImages={}",
                workId, groups.size(), previews.size(), skipped);
        return new ScribeMcpRichToolResult(payload, previews);
    }

    /**
     * 聚合单集制片包（分镜 + 来源章节正文 + 时间线事件 + 引用定妆图组 + 画风与音色），
     * 在 {@code includePreview=true} 时额外生成分镜首帧缩略图以支持多模态 AI 审图选 Take
     *
     * @param args 工具入参
     * @param ctx  工具公共上下文
     * @return 单集制片上下文映射或富媒体审图结果
     */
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
        summary.put("nextActionHint", "审图完成后可直接调用 select_shot_take(workId, episodeId, shotId, takeId 或 takeIndex) 切换当前镜头入片主图");

        @SuppressWarnings("unchecked")
        Map<String, Object> sanitizedPack = (Map<String, Object>) sanitizeInlineDataUris(ctx.convert(pack, Map.class));
        sanitizedPack.put("previewSummary", summary);

        log.info("MCP get_episode_pack 审图预览完成, workId={}, episodeId={}, shotIdFilter={}, allTakes={}, returnedImages={}, skippedImages={}",
                workId, episodeId, shotIdFilterStr, allTakes, previews.size(), skipped);
        return new ScribeMcpRichToolResult(sanitizedPack, previews);
    }

    /**
     * 计算单镜需要生成缩略图的 Take 下标列表
     *
     * @param takes    镜头全部 Take
     * @param allTakes 是否展开全部版本
     * @return 0-indexed 下标列表
     */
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

    /**
     * 规范化审图缩略图数量上限
     *
     * @param requested 请求张数
     * @return 合法张数（1~12）
     */
    private static int clampPreviewLimit(Integer requested) {
        if (requested == null) {
            return DEFAULT_MAX_PREVIEW_IMAGES;
        }
        return Math.max(1, Math.min(MAX_PREVIEW_IMAGES_LIMIT, requested));
    }

    /**
     * 递归替换序列化副本中的巨型 {@code data:image/...} 文本，避免与 ImageContent 重复占用上下文
     *
     * @param node JSON 结构树节点
     * @return 清洗后的节点
     */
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

    /**
     * 空值安全字符串格式化（用于图注拼接）
     *
     * @param value 目标字符串
     * @return 非空文本或短横线
     */
    private static String safeStr(String value) {
        return StringUtils.hasText(value) ? value.trim() : "-";
    }

    /**
     * 列出作品下分镜集，默认返回轻量摘要，显式传 includeShots=true 时附带完整镜头
     *
     * @param args 工具入参
     * @return 分镜集摘要或完整列表
     */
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

    /**
     * 新建或局部更新视觉定妆图集组
     *
     * @param args 工具入参
     * @param ctx  工具上下文
     * @return 图集组视图
     */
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

    /**
     * 切换定妆组内某张已有参考图为主参考图（支持按 imageId 或 1-indexed imageIndex 定位）
     *
     * @param args 工具入参
     * @param ctx  工具上下文
     * @return 更新后的定妆图集组视图
     */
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

    /**
     * 新建或局部更新分镜集骨架
     *
     * @param args 工具入参
     * @param ctx  工具上下文
     * @return 分镜集视图
     */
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

    /**
     * 带防误覆盖守卫的整集镜头保存
     *
     * @param args 工具入参
     * @param ctx  工具上下文
     * @return 更新后的分镜集视图或防覆盖提示
     */
    private Object saveEpisodeShotsGuarded(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        Long workId = args.id("workId");
        Long episodeId = args.id("episodeId");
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
                                + " 个镜头，默认不直接覆盖。请先调 get_episode_pack 合并后带 overwrite=true 再保存，或使用 append_shot_take 单镜回写。");
            }
        }

        StoryboardShotsSaveRequest req = ctx.convertAndValidate(
                Map.of("shots", args.raw().get("shots")),
                StoryboardShotsSaveRequest.class);
        return storyboardService.saveEpisodeShots(workId, episodeId, req);
    }

    /**
     * 执行单镜抽卡版本回写（支持直传 URL、外链转存 MinIO 与 Base64 上传）
     *
     * @param args 工具入参
     * @return 更新后的镜头视图
     */
    private StoryboardShotVO appendShotTake(ScribeMcpToolArgs args) {
        Long workId = args.id("workId");
        Long episodeId = args.id("episodeId");
        Long shotId = args.id("shotId");
        boolean persist = args.bool("persistToStorage", false);

        ResolvedMedia resolved = resolveMediaInputs(args, workId, persist);
        ShotTakeDTO take = buildTakeDto(args, resolved.imageUrl(), resolved.videoUrl());
        return plotService.appendShotTake(
                workId,
                episodeId,
                shotId,
                take,
                args.bool("select", true),
                args.string("nextStatus"));
    }

    /**
     * 上传分镜图片或视频到对象存储，并在指定分镜集与镜头时直接追加为该镜头的 Take
     *
     * @param args 工具入参
     * @return 上传结果及可选的更新后镜头信息
     */
    private Map<String, Object> uploadStoryboardMedia(ScribeMcpToolArgs args) {
        Long workId = args.id("workId");
        // 先校验作品归属，防止向他人作品目录写入对象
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

    /**
     * 统一解析 MCP 工具传入的图片/视频 Base64 或 URL，按需上传/转存到 MinIO
     *
     * @param args             工具入参
     * @param workId           作品ID
     * @param persistRemoteUrl 是否将外部 HTTP(S) URL 转存到站内 MinIO
     * @return 解析后的图片与视频直链及上传元信息
     */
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

    /**
     * 组装单镜 Take DTO
     *
     * @param args     工具入参
     * @param imageUrl 最终图片地址
     * @param videoUrl 最终视频地址
     * @return Take 请求对象
     */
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

    /**
     * 判断字符串是否为 HTTP/HTTPS 外链
     *
     * @param value 待检查地址
     * @return true 表示外链
     */
    private static boolean isHttpUrl(String value) {
        String lower = value.trim().toLowerCase();
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    /**
     * 媒体解析内部载体
     * 1. 打包最终回写的图片/视频直链以及可选的 MinIO 上传元信息
     *
     * @param imageUrl 最终图片地址
     * @param videoUrl 最终视频地址
     * @param imageVo  图片上传结果
     * @param videoVo  视频上传结果
     * @date: 2026-12-27 17:52:00
     * @author xiangqian
     */
    private record ResolvedMedia(
            /**
             * 最终图片地址
             */
            String imageUrl,
            /**
             * 最终视频地址
             */
            String videoUrl,
            /**
             * 图片上传结果
             */
            ScribeMediaUploadVO imageVo,
            /**
             * 视频上传结果
             */
            ScribeMediaUploadVO videoVo
    ) {
    }
}
