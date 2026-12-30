package com.nebula.scribe.mcp.provider;

import com.nebula.scribe.dto.ChapterCreateRequest;
import com.nebula.scribe.dto.ChapterSaveRequest;
import com.nebula.scribe.dto.VolumeSaveRequest;
import com.nebula.scribe.dto.WorkCreateRequest;
import com.nebula.scribe.dto.WorkPageQuery;
import com.nebula.scribe.dto.WorkUpdateRequest;
import com.nebula.scribe.mcp.dto.PlotPackageUploadRequest;
import com.nebula.scribe.mcp.service.ChapterParagraphs;
import com.nebula.scribe.mcp.service.ScribeMcpPlotService;
import com.nebula.scribe.mcp.spi.ScribeMcpInputSchema;
import com.nebula.scribe.mcp.spi.ScribeMcpScopes;
import com.nebula.scribe.mcp.spi.ScribeMcpToolArgs;
import com.nebula.scribe.mcp.spi.ScribeMcpToolContext;
import com.nebula.scribe.mcp.spi.ScribeMcpToolKind;
import com.nebula.scribe.mcp.spi.ScribeMcpToolProvider;
import com.nebula.scribe.mcp.spi.ScribeMcpToolSpec;
import com.nebula.scribe.service.ScribeCastingService;
import com.nebula.scribe.service.ScribeChapterService;
import com.nebula.scribe.service.ScribeLoreService;
import com.nebula.scribe.service.ScribeVolumeService;
import com.nebula.scribe.service.ScribeWorkService;
import com.nebula.scribe.vo.ChapterDetailVO;
import com.nebula.scribe.vo.ChapterListVO;
import com.nebula.scribe.vo.LoreEntryVO;
import com.nebula.scribe.vo.WorkDetailVO;
import com.nebula.scribe.vo.WorkListVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 作品、分卷与章节正稿 MCP 工具提供者（意图级收敛版）
 * 1. 提供作品列表（{@code list_works}）、可按需裁剪的开场圣经（{@code get_work_bible}）与带精确段落编号的单章读取（{@code get_chapter}）
 * 2. 提供意图级写入工具 {@code save_work}（新建/更新作品及分卷）与 {@code save_chapter}（新建、带乐观锁保存及批量上传章节）
 *
 * @date: 2026-12-26 17:55:00
 * @author xiangqian
 */
@Component
public class WorkChapterMcpToolProvider implements ScribeMcpToolProvider {

    /**
     * 作品业务服务
     */
    private final ScribeWorkService workService;

    /**
     * 分卷业务服务
     */
    private final ScribeVolumeService volumeService;

    /**
     * 章节业务服务
     */
    private final ScribeChapterService chapterService;

    /**
     * 设定库服务（组装开场圣经里的固定设定）
     */
    private final ScribeLoreService loreService;

    /**
     * 视觉定妆服务（组装画风圣经与角色音色）
     */
    private final ScribeCastingService castingService;

    /**
     * 可选复合剧情服务（承接 save_chapter 的批量上传模式）
     */
    private final ScribeMcpPlotService plotService;

    /**
     * 构造作品与章节 MCP 工具提供者（Spring 自动装配入口）
     *
     * @param workService    作品业务服务
     * @param volumeService  分卷业务服务
     * @param chapterService 章节业务服务
     * @param loreService    设定库服务
     * @param castingService 视觉定妆服务
     * @param plotService    复合剧情服务
     */
    @Autowired
    public WorkChapterMcpToolProvider(ScribeWorkService workService,
                                      ScribeVolumeService volumeService,
                                      ScribeChapterService chapterService,
                                      ScribeLoreService loreService,
                                      ScribeCastingService castingService,
                                      @Autowired(required = false) ScribeMcpPlotService plotService) {
        this.workService = workService;
        this.volumeService = volumeService;
        this.chapterService = chapterService;
        this.loreService = loreService;
        this.castingService = castingService;
        this.plotService = plotService;
    }

    /**
     * 兼容构造器（供不依赖 plotService 的单元测试使用）
     *
     * @param workService    作品业务服务
     * @param volumeService  分卷业务服务
     * @param chapterService 章节业务服务
     * @param loreService    设定库服务
     * @param castingService 视觉定妆服务
     */
    public WorkChapterMcpToolProvider(ScribeWorkService workService,
                                      ScribeVolumeService volumeService,
                                      ScribeChapterService chapterService,
                                      ScribeLoreService loreService,
                                      ScribeCastingService castingService) {
        this(workService, volumeService, chapterService, loreService, castingService, null);
    }

    /**
     * 返回分组唯一标识
     *
     * @return 分组标识
     */
    @Override
    public String groupId() {
        return "writing";
    }

    /**
     * 返回分组展示名称
     *
     * @return 分组名称
     */
    @Override
    public String groupName() {
        return "作品与章节写作";
    }

    /**
     * 返回分组说明
     *
     * @return 分组用途描述
     */
    @Override
    public String groupDescription() {
        return "读取作品圣经、卷章目录与正文，支持新建/修改作品与分卷，以及单章新建、乐观锁保存与批量上传章节。";
    }

    /**
     * 返回分组排序优先级
     *
     * @return 排序值
     */
    @Override
    public int order() {
        return 10;
    }

    /**
     * 注册作品与写作域 5 个意图级 MCP 工具
     *
     * @param ctx MCP 公共上下文
     * @return 工具规范列表
     */
    @Override
    public List<ScribeMcpToolSpec> provide(ScribeMcpToolContext ctx) {
        ScribeMcpInputSchema volumeSchema = ScribeMcpInputSchema.object()
                .id("volumeId", "分卷ID（不传为新建，传入为更新）")
                .string("title", "分卷标题（新建可留空自动命名为第 N 卷）")
                .string("synopsis", "本卷梗概");

        ScribeMcpInputSchema batchChapterItemSchema = ScribeMcpInputSchema.object()
                .string("title", "章节标题")
                .string("synopsis", "本章梗概")
                .oneOf("status", "章节状态", "outline", "drafting", "revising", "done")
                .string("content", "章节正文（纯文本）")
                .required("title");

        return List.of(
                new ScribeMcpToolSpec(
                        "list_works",
                        "列出我的作品",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "分页查询当前作者名下作品列表，支持按关键词、作品形态、连载状态与排序方式筛选。",
                        null,
                        ScribeMcpInputSchema.object()
                                .string("keyword", "关键词，匹配书名或一句话简介")
                                .oneOf("workType", "作品形态过滤：novel 小说 / script 剧本与视频脚本 / short_drama 短剧与漫剧 / world_ip IP 世界观圣经",
                                        "novel", "script", "short_drama", "world_ip")
                                .oneOf("status", "作品状态过滤", "draft", "serializing", "paused", "finished")
                                .oneOf("sort", "排序方式：recent 最近编辑 / created 创建时间 / words 字数 / title 标题",
                                        "recent", "created", "words", "title")
                                .integer("pageNum", "页码，默认 1", 1, 1000)
                                .integer("pageSize", "每页条数，默认 20", 1, 100)
                                .build(),
                        this::listWorks),

                new ScribeMcpToolSpec(
                        "get_work_bible",
                        "获取作品圣经与卷章目录",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "一次拉取作品详情、卷章目录（不含正文）、全剧画风圣经、已固定设定条目及角色音色档案。"
                                + "可通过 sections 按需裁剪返回区块（例如仅传 sections=[\"toc\"] 获取轻量卷章目录）。",
                        "只读聚合接口，开始续写、改稿或分镜拆解前推荐优先调用。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .strings("sections", "可选返回区块：work / toc / styleBible / pinnedLore / characterVoices；不传默认返回全部")
                                .required("workId")
                                .build(),
                        args -> getWorkBible(args.id("workId"), args.stringList("sections"))),

                new ScribeMcpToolSpec(
                        "get_chapter",
                        "读取单章正文、精确段落编号与修订号",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "读取指定章节的完整纯文本正文、精确 1-indexed 段落列表（paragraphs，供分镜 sourceParagraphs 直接准确引用）、梗概、状态、上下章导航锚点及当前 revision（乐观锁修订号）。改章前必须先调此工具获取最新 revision。",
                        "服务端已按统一非空行规则切分 paragraphs（index 从 1 开始），请直接引用 index，不要手数换行以免错位。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("chapterId", "章节ID")
                                .required("workId", "chapterId")
                                .build(),
                        args -> getStructuredChapterDetail(args.id("workId"), args.id("chapterId"))),

                new ScribeMcpToolSpec(
                        "save_work",
                        "新建/更新作品或管理分卷",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.CHAPTER_WRITE,
                        "意图级作品与分卷写入工具：不传 workId 时新建作品（title 必填）；传入 workId 时局部更新作品元信息（未传字段沿用原值）；"
                                + "传入 volume 对象时新建或更新该作品的分卷（不传 volume.volumeId 为新建分卷，传入为更新分卷）。",
                        "若需一次性导入整部新作品+多章正文+设定+关系+时间线，请优先使用 upload_plot_package。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID（不传为新建作品，传入为更新作品或管理其分卷）")
                                .string("title", "作品标题（新建作品时必填，最多 100 字）")
                                .oneOf("workType", "作品形态（新建默认 novel）：novel / script / short_drama / world_ip",
                                        "novel", "script", "short_drama", "world_ip")
                                .strings("enabledModules", "启用的能力模块列表（如 editor/memory/lore/timeline/relations/casting/voice/storyboard/canvas/episodes）")
                                .string("summary", "一句话简介（最多 200 字）")
                                .string("logline", "一句话立意或核心冲突（最多 300 字）")
                                .string("intro", "作品详细简介")
                                .oneOf("audience", "目标读者定位", "male", "female", "general")
                                .string("genre", "题材类型，如：古风悬疑、都市逆袭")
                                .strings("tags", "作品标签列表（最多 10 个）")
                                .strings("protagonists", "主角姓名列表（最多 5 个）")
                                .integer("targetWordCount", "目标总字数", 1000, 100_000_000)
                                .oneOf("status", "作品状态（更新时有效）", "draft", "serializing", "paused", "finished")
                                .nestedObject("volume", "可选：新建或更新分卷（含 volumeId/title/synopsis）", volumeSchema)
                                .build(),
                        args -> saveWorkOrVolume(args, ctx)),

                new ScribeMcpToolSpec(
                        "save_chapter",
                        "新建、保存或批量上传章节",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.CHAPTER_WRITE,
                        "统一的章节写入工具，支持三种模式："
                                + "1) 单章新建：不传 chapterId 且不传 chapters，在作品或指定 volumeId 下新建章节（若同时传 content/synopsis/status 会一并写入）；"
                                + "2) 单章更新：传 chapterId 与从 get_chapter 获取的最新 revision，按乐观锁局部更新正文/标题/梗概/状态；"
                                + "3) 批量上传：传 chapters 数组一次性上传多章正文（支持 updateByTitle=true 按标题更新既有草稿）。",
                        "更新已有章节强制校验 revision 乐观锁防并发覆盖；整部新剧情连同设定/关系/时间线导入请用 upload_plot_package。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("chapterId", "章节ID（单章更新时必填；新建或批量上传时不传）")
                                .id("volumeId", "可选所属分卷ID（新建单章或批量上传时生效）")
                                .integer("revision", "单章更新时必填：当前章节最新修订号（来自 get_chapter）", 0, Integer.MAX_VALUE)
                                .string("title", "单章标题（新建留空自动命名）")
                                .string("synopsis", "单章梗概")
                                .oneOf("status", "单章状态", "outline", "drafting", "revising", "done")
                                .string("content", "单章纯文本正文")
                                .arrayOfObjects("chapters", "批量上传模式：多章正文列表（传入此字段即走批量模式）", batchChapterItemSchema)
                                .bool("updateByTitle", "批量上传模式：是否按章节标题更新已有章节，默认 false")
                                .required("workId")
                                .build(),
                        args -> saveOrBatchChapters(args, ctx))
        );
    }

    /**
     * 读取单章详情并附带精确 1-indexed 段落编号列表与上下章导航锚点
     *
     * @param workId    作品ID
     * @param chapterId 章节ID
     * @return 结构化章节视图
     */
    private Map<String, Object> getStructuredChapterDetail(Long workId, Long chapterId) {
        ChapterDetailVO detail = chapterService.detail(workId, chapterId);
        Map<String, Object> out = ChapterParagraphs.toStructuredChapter(detail);

        List<ChapterListVO> toc = chapterService.list(workId);
        if (toc != null && !toc.isEmpty()) {
            int idx = -1;
            for (int i = 0; i < toc.size(); i++) {
                if (chapterId.equals(toc.get(i).getId())) {
                    idx = i;
                    break;
                }
            }
            if (idx >= 0) {
                out.put("chapterIndex", idx + 1);
                out.put("totalChapters", toc.size());
                if (idx > 0) {
                    ChapterListVO prev = toc.get(idx - 1);
                    out.put("prevChapter", Map.of("id", String.valueOf(prev.getId()), "title", prev.getTitle() != null ? prev.getTitle() : ""));
                }
                if (idx + 1 < toc.size()) {
                    ChapterListVO next = toc.get(idx + 1);
                    out.put("nextChapter", Map.of("id", String.valueOf(next.getId()), "title", next.getTitle() != null ? next.getTitle() : ""));
                }
            }
        }
        return out;
    }

    /**
     * 聚合构建作品写作与短剧编导开场包（支持 sections 按需裁剪）
     *
     * @param workId   作品ID
     * @param sections 可选区块过滤列表
     * @return 聚合上下文映射
     */
    private Map<String, Object> getWorkBible(Long workId, List<String> sections) {
        Set<String> filter = (sections == null || sections.isEmpty()) ? Set.of() : new LinkedHashSet<>(sections);
        boolean all = filter.isEmpty();

        Map<String, Object> bible = new LinkedHashMap<>();
        bible.put("workId", String.valueOf(workId));

        // 仅拉取目录时无需查作品详情和画风/设定，极致省开销
        if (!all && filter.size() == 1 && filter.contains("toc")) {
            bible.put("volumes", volumeService.list(workId));
            bible.put("chapters", chapterService.list(workId));
            return bible;
        }

        WorkDetailVO work = workService.detail(workId);
        List<String> enabledModules = work.getEnabledModules();
        boolean includeCasting = enabledModules == null || enabledModules.contains("casting");
        boolean includeVoice = enabledModules == null || enabledModules.contains("voice");

        if (all || filter.contains("work")) {
            bible.put("work", work);
            bible.put("workType", work.getWorkType());
            bible.put("enabledModules", enabledModules);
        }
        if (all || filter.contains("toc")) {
            bible.put("volumes", volumeService.list(workId));
            bible.put("chapters", chapterService.list(workId));
        }
        if ((all || filter.contains("styleBible")) && includeCasting) {
            bible.put("styleBible", castingService.getStyleBible(workId));
        }
        if (all || filter.contains("pinnedLore")) {
            List<LoreEntryVO> pinnedSummaries = loreService.list(workId, null).stream()
                    .filter(entry -> Boolean.TRUE.equals(entry.getPinned()))
                    .toList();
            List<LoreEntryVO> pinnedDetails = pinnedSummaries.stream()
                    .map(entry -> loreService.detail(workId, entry.getId()))
                    .toList();
            bible.put("pinnedLore", pinnedDetails);
        }
        if ((all || filter.contains("characterVoices")) && includeVoice) {
            bible.put("characterVoices", castingService.listVoices(workId));
        }
        return bible;
    }

    /**
     * 分页查询作品列表
     *
     * @param args 工具入参
     * @return 分页结果
     */
    private Object listWorks(ScribeMcpToolArgs args) {
        WorkPageQuery query = new WorkPageQuery();
        query.setKeyword(args.string("keyword"));
        query.setWorkType(args.string("workType"));
        query.setStatus(args.string("status"));
        query.setSort(args.string("sort"));
        Integer pageNum = args.optionalInt("pageNum");
        Integer pageSize = args.optionalInt("pageSize");
        if (pageNum != null) {
            query.setPageNum(pageNum);
        }
        if (pageSize != null) {
            query.setPageSize(pageSize);
        }
        return workService.page(query);
    }

    /**
     * 统一处理新建作品、更新作品与新建/更新分卷
     *
     * @param args 工具入参
     * @param ctx  工具上下文
     * @return 作品或分卷保存结果
     */
    @SuppressWarnings("unchecked")
    private Object saveWorkOrVolume(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        Long workId = args.optionalId("workId");
        Object rawVolume = args.raw().get("volume");
        boolean hasVolume = rawVolume instanceof Map<?, ?>;
        boolean hasWorkFields = args.has("title") || args.has("workType") || args.has("enabledModules")
                || args.has("summary") || args.has("logline") || args.has("intro")
                || args.has("audience") || args.has("genre") || args.has("tags")
                || args.has("protagonists") || args.has("targetWordCount") || args.has("status");

        Object workResult = null;
        if (workId == null) {
            Map<String, Object> createMap = new LinkedHashMap<>(args.raw());
            createMap.remove("volume");
            WorkCreateRequest createReq = ctx.convertAndValidate(createMap, WorkCreateRequest.class);
            WorkListVO created = workService.create(createReq);
            workId = created.getId();
            workResult = created;
        } else if (hasWorkFields || !hasVolume) {
            workResult = updateWorkMerged(args, ctx);
        }

        if (!hasVolume) {
            return workResult;
        }

        ScribeMcpToolArgs volArgs = new ScribeMcpToolArgs((Map<String, Object>) rawVolume);
        Long volumeId = volArgs.optionalId("volumeId");
        VolumeSaveRequest volReq = new VolumeSaveRequest();
        volReq.setTitle(volArgs.string("title"));
        volReq.setSynopsis(volArgs.string("synopsis"));
        ctx.validate(volReq);
        Object volumeResult = volumeId == null
                ? volumeService.create(workId, volReq)
                : volumeService.update(workId, volumeId, volReq);

        if (workResult == null) {
            return volumeResult;
        }
        Map<String, Object> combined = new LinkedHashMap<>();
        combined.put("work", workResult);
        combined.put("volume", volumeResult);
        return combined;
    }

    /**
     * 统一处理单章新建、带乐观锁保存与多章批量上传
     *
     * @param args 工具入参
     * @param ctx  工具上下文
     * @return 章节详情或批量上传回执
     */
    private Object saveOrBatchChapters(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        Long workId = args.id("workId");
        if (args.raw().get("chapters") instanceof List<?> batchList && !batchList.isEmpty()) {
            if (plotService == null) {
                throw new IllegalStateException("批量上传章节服务未注入");
            }
            PlotPackageUploadRequest holder = ctx.convert(args.raw(), PlotPackageUploadRequest.class);
            return plotService.batchUploadChapters(
                    workId,
                    args.optionalId("volumeId"),
                    holder.getChapters(),
                    args.bool("updateByTitle", false));
        }

        Long chapterId = args.optionalId("chapterId");
        if (chapterId == null) {
            ChapterCreateRequest createReq = new ChapterCreateRequest();
            createReq.setTitle(args.string("title"));
            createReq.setVolumeId(args.optionalId("volumeId"));
            ctx.validate(createReq);
            ChapterDetailVO created = chapterService.create(workId, createReq);

            boolean hasInitialBody = args.has("content") || args.has("synopsis") || args.has("status");
            if (!hasInitialBody) {
                return created;
            }
            ChapterSaveRequest saveReq = new ChapterSaveRequest();
            saveReq.setTitle(args.has("title") ? args.string("title") : created.getTitle());
            saveReq.setSynopsis(args.string("synopsis"));
            saveReq.setStatus(args.string("status"));
            saveReq.setContent(args.string("content"));
            saveReq.setRevision(created.getRevision() != null ? created.getRevision() : 0L);
            ctx.validate(saveReq);
            return chapterService.save(workId, created.getId(), saveReq);
        }

        ChapterSaveRequest req = new ChapterSaveRequest();
        req.setTitle(args.string("title"));
        req.setSynopsis(args.string("synopsis"));
        req.setStatus(args.string("status"));
        req.setContent(args.string("content"));
        req.setRevision(args.id("revision"));
        ctx.validate(req);
        return chapterService.save(workId, chapterId, req);
    }

    /**
     * 以局部合并语义更新作品详情，避免未传字段清空既有数据
     *
     * @param args 工具入参
     * @param ctx  工具上下文
     * @return 更新后的作品详情
     */
    private WorkDetailVO updateWorkMerged(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        Long workId = args.id("workId");
        WorkDetailVO existing = workService.detail(workId);

        WorkUpdateRequest req = new WorkUpdateRequest();
        req.setTitle(args.has("title") ? args.string("title") : existing.getTitle());
        req.setWorkType(args.has("workType") ? args.string("workType") : existing.getWorkType());
        req.setEnabledModules(args.has("enabledModules") ? args.stringList("enabledModules") : existing.getEnabledModules());
        req.setSummary(args.has("summary") ? args.string("summary") : existing.getSummary());
        req.setLogline(args.has("logline") ? args.string("logline") : existing.getLogline());
        req.setIntro(args.has("intro") ? args.string("intro") : existing.getIntro());
        req.setAudience(args.has("audience") ? args.string("audience") : existing.getAudience());
        req.setGenre(args.has("genre") ? args.string("genre") : existing.getGenre());
        req.setTags(args.has("tags") ? args.stringList("tags") : existing.getTags());
        req.setProtagonists(args.has("protagonists") ? args.stringList("protagonists") : existing.getProtagonists());
        req.setTargetWordCount(args.has("targetWordCount")
                ? args.optionalInt("targetWordCount")
                : existing.getTargetWordCount());
        req.setStatus(args.has("status") ? args.string("status") : existing.getStatus());

        ctx.validate(req);
        return workService.update(workId, req);
    }
}
