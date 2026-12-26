package com.nebula.scribe.mcp.provider;

import com.nebula.scribe.dto.LoreRelationSaveRequest;
import com.nebula.scribe.dto.LoreSaveRequest;
import com.nebula.scribe.dto.TimelineEventSaveRequest;
import com.nebula.scribe.mcp.spi.ScribeMcpInputSchema;
import com.nebula.scribe.mcp.spi.ScribeMcpScopes;
import com.nebula.scribe.mcp.spi.ScribeMcpToolArgs;
import com.nebula.scribe.mcp.spi.ScribeMcpToolContext;
import com.nebula.scribe.mcp.spi.ScribeMcpToolKind;
import com.nebula.scribe.mcp.spi.ScribeMcpToolProvider;
import com.nebula.scribe.mcp.spi.ScribeMcpToolSpec;
import com.nebula.scribe.service.ScribeLoreService;
import com.nebula.scribe.service.ScribeRelationService;
import com.nebula.scribe.service.ScribeTimelineService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 设定库、人物关系网与剧情时间线 MCP 工具提供者
 * 1. 提供人物/场景/势力/物品/规则设定、关系边与故事时间线的只读查询能力
 * 2. 提供设定条目、关系边与时间线事件的新建/更新能力，自动校验跨作品隔离
 *
 * @date: 2026-12-26 17:55:00
 * @author xiangqian
 */
@Component
@RequiredArgsConstructor
public class LoreTimelineMcpToolProvider implements ScribeMcpToolProvider {

    /**
     * 设定库服务
     */
    private final ScribeLoreService loreService;

    /**
     * 设定关系网服务
     */
    private final ScribeRelationService relationService;

    /**
     * 剧情时间线服务
     */
    private final ScribeTimelineService timelineService;

    /**
     * 返回分组唯一标识
     *
     * @return 分组标识
     */
    @Override
    public String groupId() {
        return "world";
    }

    /**
     * 返回分组展示名称
     *
     * @return 分组名称
     */
    @Override
    public String groupName() {
        return "设定、关系与时间线";
    }

    /**
     * 返回分组说明
     *
     * @return 分组用途描述
     */
    @Override
    public String groupDescription() {
        return "维护小说世界观设定（人物/地点/势力/物品/规则）、人物关系图谱与多轨故事时间线。";
    }

    /**
     * 返回分组排序优先级
     *
     * @return 排序值
     */
    @Override
    public int order() {
        return 30;
    }

    /**
     * 注册世界观与剧情线域全部 MCP 工具
     *
     * @param ctx MCP 公共上下文
     * @return 工具规范列表
     */
    @Override
    public List<ScribeMcpToolSpec> provide(ScribeMcpToolContext ctx) {
        return List.of(
                new ScribeMcpToolSpec(
                        "list_lore",
                        "列出作品设定条目",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "按类型筛选并列出作品下的设定条目摘要（不含长篇 detail，点开单条再用 get_lore）。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .oneOf("kind", "可选设定类型", "character", "location", "faction", "item", "rule")
                                .required("workId")
                                .build(),
                        args -> loreService.list(args.id("workId"), args.string("kind"))),

                new ScribeMcpToolSpec(
                        "get_lore",
                        "读取单条设定详情",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "读取指定设定条目的完整信息，包含 Markdown 格式的详细设定 detail。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("entryId", "设定条目ID")
                                .required("workId", "entryId")
                                .build(),
                        args -> loreService.detail(args.id("workId"), args.id("entryId"))),

                new ScribeMcpToolSpec(
                        "list_relations",
                        "列出设定关系网",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "获取作品下所有人物与设定之间的有向关系边列表，用于理解阵营冲突与伏笔连线。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .required("workId")
                                .build(),
                        args -> relationService.list(args.id("workId"))),

                new ScribeMcpToolSpec(
                        "list_timeline",
                        "列出剧情时间线",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "按故事发生顺序获取作品时间线事件列表，可按故事线（主线/支线/暗线/回忆）过滤。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .oneOf("track", "可选故事线过滤", "main", "sub", "hidden", "flashback")
                                .required("workId")
                                .build(),
                        args -> {
                            String track = args.string("track");
                            var events = timelineService.list(args.id("workId"));
                            if (!StringUtils.hasText(track)) {
                                return events;
                            }
                            return events.stream().filter(ev -> track.equals(ev.getTrack())).toList();
                        }),

                new ScribeMcpToolSpec(
                        "save_lore",
                        "新建或更新设定条目",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.LORE_WRITE,
                        "不传 entryId 时新建设定条目；传入 entryId 时覆盖更新该条设定。同一作品内设定名称必须唯一。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("entryId", "设定条目ID（不传为新建，传入为更新）")
                                .oneOf("kind", "设定类型", "character", "location", "faction", "item", "rule")
                                .string("name", "设定名称（作品内唯一）")
                                .strings("aliases", "别名列表")
                                .string("summary", "一句话概述")
                                .string("detail", "详细设定（Markdown）")
                                .strings("tags", "标签列表")
                                .bool("pinned", "是否固定为 AI 默认上下文")
                                .required("workId", "kind", "name")
                                .build(),
                        args -> saveLore(args, ctx)),

                new ScribeMcpToolSpec(
                        "create_relation",
                        "新建设定关系边",
                        ScribeMcpToolKind.ADD,
                        ScribeMcpScopes.LORE_WRITE,
                        "在两个同作品设定条目之间新建一条有向关系边（支持同盟、敌对、隐秘、归属、其他类别）。",
                        "自动校验 sourceId 与 targetId 属于当前作品且不为同一节点。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("sourceId", "源设定条目ID")
                                .id("targetId", "目标设定条目ID")
                                .string("label", "关系标签，如：师徒 / 旧识 / 宿敌")
                                .oneOf("category", "关系语义类别", "ally", "rival", "secret", "belong", "other")
                                .string("note", "关系备注或伏笔说明")
                                .required("workId", "sourceId", "targetId", "label", "category")
                                .build(),
                        args -> {
                            LoreRelationSaveRequest req = new LoreRelationSaveRequest();
                            req.setSourceId(args.id("sourceId"));
                            req.setTargetId(args.id("targetId"));
                            req.setLabel(args.requiredString("label"));
                            req.setCategory(args.requiredString("category"));
                            req.setNote(args.string("note"));
                            ctx.validate(req);
                            return relationService.create(args.id("workId"), req);
                        }),

                new ScribeMcpToolSpec(
                        "save_timeline_event",
                        "新建或更新剧情时间线事件",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.LORE_WRITE,
                        "不传 eventId 时在时间线末尾新增剧情节点；传入 eventId 时更新对应事件。",
                        "关联章节与涉及设定均自动校验同作品归属。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("eventId", "时间线事件ID（不传为新建，传入为更新）")
                                .string("timeLabel", "故事内时间标签")
                                .string("title", "事件标题")
                                .string("summary", "事件经过、因果与伏笔备忘")
                                .oneOf("track", "所属故事线", "main", "sub", "hidden", "flashback")
                                .id("chapterId", "可选关联章节ID")
                                .ids("loreIds", "可选涉及的设定条目ID列表")
                                .required("workId", "timeLabel", "title", "track")
                                .build(),
                        args -> saveTimelineEvent(args, ctx))
        );
    }

    /**
     * 新建或更新设定条目
     *
     * @param args 工具入参
     * @param ctx  工具上下文
     * @return 设定视图
     */
    private Object saveLore(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        Long workId = args.id("workId");
        Long entryId = args.optionalId("entryId");
        LoreSaveRequest req = new LoreSaveRequest();
        req.setKind(args.requiredString("kind"));
        req.setName(args.requiredString("name"));
        req.setAliases(args.stringList("aliases"));
        req.setSummary(args.string("summary"));
        req.setDetail(args.string("detail"));
        req.setTags(args.stringList("tags"));
        req.setPinned(args.optionalBool("pinned"));
        ctx.validate(req);
        if (entryId == null) {
            return loreService.create(workId, req);
        }
        return loreService.update(workId, entryId, req);
    }

    /**
     * 新建或更新剧情时间线事件
     *
     * @param args 工具入参
     * @param ctx  工具上下文
     * @return 时间线事件视图
     */
    private Object saveTimelineEvent(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        Long workId = args.id("workId");
        Long eventId = args.optionalId("eventId");
        TimelineEventSaveRequest req = new TimelineEventSaveRequest();
        req.setTimeLabel(args.requiredString("timeLabel"));
        req.setTitle(args.requiredString("title"));
        req.setSummary(args.string("summary"));
        req.setTrack(args.requiredString("track"));
        req.setChapterId(args.optionalId("chapterId"));
        req.setLoreIds(args.idList("loreIds"));
        ctx.validate(req);
        if (eventId == null) {
            return timelineService.create(workId, req);
        }
        return timelineService.update(workId, eventId, req);
    }
}
