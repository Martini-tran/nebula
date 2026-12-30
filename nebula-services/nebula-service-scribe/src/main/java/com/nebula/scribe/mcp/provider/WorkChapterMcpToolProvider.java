package com.nebula.scribe.mcp.provider;

import com.nebula.scribe.dto.ChapterCreateRequest;
import com.nebula.scribe.dto.ChapterSaveRequest;
import com.nebula.scribe.dto.VolumeSaveRequest;
import com.nebula.scribe.dto.WorkCreateRequest;
import com.nebula.scribe.dto.WorkPageQuery;
import com.nebula.scribe.dto.WorkUpdateRequest;
import com.nebula.scribe.mcp.service.ChapterParagraphs;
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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 作品、分卷与章节正稿 MCP 工具提供者
 * 1. 提供写作开场复合包（{@code get_work_bible}）与作品/目录/正文查询工具
 * 2. 提供新建与修改作品、分卷、章节的能力，章节保存强校验 {@code revision} 乐观锁防并发覆盖
 *
 * @date: 2026-12-26 17:55:00
 * @author xiangqian
 */
@Component
@RequiredArgsConstructor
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
        return "读取作品圣经与目录正文，支持新建/修改作品、分卷与带乐观锁校验的章节正文保存。";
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
     * 注册作品与写作域全部 MCP 工具
     *
     * @param ctx MCP 公共上下文
     * @return 工具规范列表
     */
    @Override
    public List<ScribeMcpToolSpec> provide(ScribeMcpToolContext ctx) {
        return List.of(
                new ScribeMcpToolSpec(
                        "get_work_bible",
                        "获取作品写作与编导开场包",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "一次拉取作品详情、卷章目录（不含正文）、全剧画风圣经、已固定设定条目（含详细设定）及角色音色档案。"
                                + "开始续写、改稿或分镜拆解前推荐优先调用此工具。",
                        "只读聚合接口，单次调用即可替代多次基础查询。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .required("workId")
                                .build(),
                        args -> getWorkBible(args.id("workId"))),

                new ScribeMcpToolSpec(
                        "list_works",
                        "列出我的作品",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "分页查询当前作者名下作品列表，支持按关键词、连载状态与排序方式筛选。",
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
                        "get_toc",
                        "获取作品卷章目录",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "获取作品全部分卷与章节目录（含章节ID、标题、梗概、状态与字数，不含正文以节省上下文）。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .required("workId")
                                .build(),
                        args -> {
                            Long workId = args.id("workId");
                            Map<String, Object> toc = new LinkedHashMap<>();
                            toc.put("workId", String.valueOf(workId));
                            toc.put("volumes", volumeService.list(workId));
                            toc.put("chapters", chapterService.list(workId));
                            return toc;
                        }),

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
                        "create_work",
                        "新建作品",
                        ScribeMcpToolKind.ADD,
                        ScribeMcpScopes.CHAPTER_WRITE,
                        "在当前作者名下新建一部长篇小说/短剧底本作品，初始状态为构思中（draft）。",
                        null,
                        ScribeMcpInputSchema.object()
                                .string("title", "作品标题（必填，最多 100 字）")
                                .oneOf("workType", "作品形态（默认 novel）：novel 小说 / script 剧本与视频脚本 / short_drama 短剧与漫剧 / world_ip IP 世界观圣经",
                                        "novel", "script", "short_drama", "world_ip")
                                .strings("enabledModules", "可选能力模块列表（如 editor/memory/lore/timeline/relations/casting/voice/storyboard/canvas/episodes），留空按 workType 取默认组合")
                                .string("summary", "一句话简介（最多 200 字）")
                                .string("logline", "一句话立意或核心冲突（最多 300 字）")
                                .string("intro", "作品详细简介")
                                .oneOf("audience", "目标读者定位", "male", "female", "general")
                                .string("genre", "题材类型，如：古风悬疑、都市逆袭")
                                .strings("tags", "作品标签列表（最多 10 个）")
                                .strings("protagonists", "主角姓名列表（最多 5 个）")
                                .integer("targetWordCount", "目标总字数", 1000, 100_000_000)
                                .required("title")
                                .build(),
                        args -> workService.create(ctx.convertAndValidate(args.raw(), WorkCreateRequest.class))),

                new ScribeMcpToolSpec(
                        "update_work",
                        "更新作品信息",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.CHAPTER_WRITE,
                        "更新已有作品的标题、简介、题材、标签、主角列表或连载状态；未传入的字段默认沿用原作品值。",
                        "服务端自动以原作品详情补齐未传字段，避免误清空已有简介或标签。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .string("title", "作品标题")
                                .oneOf("workType", "作品形态：novel / script / short_drama / world_ip",
                                        "novel", "script", "short_drama", "world_ip")
                                .strings("enabledModules", "启用的能力模块列表")
                                .string("summary", "一句话简介")
                                .string("logline", "一句话立意")
                                .string("intro", "作品详细简介")
                                .oneOf("audience", "目标读者定位", "male", "female", "general")
                                .string("genre", "题材类型")
                                .strings("tags", "作品标签列表")
                                .strings("protagonists", "主角姓名列表")
                                .integer("targetWordCount", "目标总字数", 1000, 100_000_000)
                                .oneOf("status", "作品状态", "draft", "serializing", "paused", "finished")
                                .required("workId")
                                .build(),
                        args -> updateWorkMerged(args, ctx)),

                new ScribeMcpToolSpec(
                        "save_volume",
                        "新建或修改分卷",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.CHAPTER_WRITE,
                        "不传 volumeId 时在作品末尾新建一卷（首卷会自动收编既有无卷章节）；传入 volumeId 时修改卷名与卷梗概。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("volumeId", "分卷ID（不传为新建，传入为更新）")
                                .string("title", "分卷标题（新建可留空自动命名为第 N 卷）")
                                .string("synopsis", "本卷梗概")
                                .required("workId")
                                .build(),
                        args -> saveVolume(args, ctx)),

                new ScribeMcpToolSpec(
                        "create_chapter",
                        "新建章节",
                        ScribeMcpToolKind.ADD,
                        ScribeMcpScopes.CHAPTER_WRITE,
                        "在作品或指定分卷末尾新建空白章节，返回章节详情及初始 revision。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("volumeId", "所属分卷ID（有卷作品不传则放进最后一卷，无卷作品请勿传）")
                                .string("title", "章节标题（留空按第 N 章自动命名）")
                                .required("workId")
                                .build(),
                        args -> {
                            ChapterCreateRequest req = new ChapterCreateRequest();
                            req.setTitle(args.string("title"));
                            req.setVolumeId(args.optionalId("volumeId"));
                            ctx.validate(req);
                            return chapterService.create(args.id("workId"), req);
                        }),

                new ScribeMcpToolSpec(
                        "save_chapter",
                        "保存章节内容",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.CHAPTER_WRITE,
                        "局部更新章节标题、梗概、状态或纯文本正文。必须携带通过 get_chapter 获取的最新 revision 修订号。",
                        "强制 revision 乐观锁校验：若章节已在网页端被修改，会返回冲突提示而非覆盖手稿。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("chapterId", "章节ID")
                                .integer("revision", "当前章节最新修订号（必填，来自 get_chapter 或 create_chapter）", 0, Integer.MAX_VALUE)
                                .string("title", "章节标题")
                                .string("synopsis", "本章梗概")
                                .oneOf("status", "章节状态", "outline", "drafting", "revising", "done")
                                .string("content", "章节纯文本正文")
                                .required("workId", "chapterId", "revision")
                                .build(),
                        args -> {
                            ChapterSaveRequest req = new ChapterSaveRequest();
                            req.setTitle(args.string("title"));
                            req.setSynopsis(args.string("synopsis"));
                            req.setStatus(args.string("status"));
                            req.setContent(args.string("content"));
                            req.setRevision(args.id("revision"));
                            ctx.validate(req);
                            return chapterService.save(args.id("workId"), args.id("chapterId"), req);
                        })
        );
    }

    /**
     * 读取单章详情并附带精确 1-indexed 段落编号列表与上下章导航锚点，避免大模型数错段落或遗漏上下文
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
     * 聚合构建作品写作与短剧编导开场包
     *
     * @param workId 作品ID
     * @return 聚合上下文映射
     */
    private Map<String, Object> getWorkBible(Long workId) {
        WorkDetailVO work = workService.detail(workId);
        List<LoreEntryVO> pinnedSummaries = loreService.list(workId, null).stream()
                .filter(entry -> Boolean.TRUE.equals(entry.getPinned()))
                .toList();
        List<LoreEntryVO> pinnedDetails = pinnedSummaries.stream()
                .map(entry -> loreService.detail(workId, entry.getId()))
                .toList();

        List<String> enabledModules = work.getEnabledModules();
        boolean includeCasting = enabledModules == null || enabledModules.contains("casting");
        boolean includeVoice = enabledModules == null || enabledModules.contains("voice");

        Map<String, Object> bible = new LinkedHashMap<>();
        bible.put("work", work);
        bible.put("workType", work.getWorkType());
        bible.put("enabledModules", enabledModules);
        bible.put("volumes", volumeService.list(workId));
        bible.put("chapters", chapterService.list(workId));
        if (includeCasting) {
            bible.put("styleBible", castingService.getStyleBible(workId));
        }
        bible.put("pinnedLore", pinnedDetails);
        if (includeVoice) {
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

    /**
     * 新建或更新分卷
     *
     * @param args 工具入参
     * @param ctx  工具上下文
     * @return 分卷视图
     */
    private Object saveVolume(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        Long workId = args.id("workId");
        Long volumeId = args.optionalId("volumeId");
        VolumeSaveRequest req = new VolumeSaveRequest();
        req.setTitle(args.string("title"));
        req.setSynopsis(args.string("synopsis"));
        ctx.validate(req);
        if (volumeId == null) {
            return volumeService.create(workId, req);
        }
        return volumeService.update(workId, volumeId, req);
    }
}
