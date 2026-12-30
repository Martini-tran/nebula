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
 * 设定库、人物关系网与剧情时间线 MCP 工具提供者（意图级收敛版）
 * 1. 通过 {@code query_world_data} 统一承接设定列表/单条详情、人物关系网与故事时间线查询
 * 2. 通过 {@code save_world_data} 统一承接设定条目、关系边与时间线事件的新建/更新，自动校验跨作品隔离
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
     * 注册世界观与剧情线域 2 个意图级 MCP 工具
     *
     * @param ctx MCP 公共上下文
     * @return 工具规范列表
     */
    @Override
    public List<ScribeMcpToolSpec> provide(ScribeMcpToolContext ctx) {
        return List.of(
                new ScribeMcpToolSpec(
                        "query_world_data",
                        "查询设定库、关系网与时间线",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "统一的世界观只读查询工具：按 type 切换查询对象——"
                                + "1) type=lore：不传 entryId 时按 kind 列出设定摘要，传入 entryId 时返回该条设定完整 Markdown 详情；"
                                + "2) type=relations：列出作品下全部有向人物/设定关系边；"
                                + "3) type=timeline：列出剧情时间线事件（可按 track 过滤故事线）。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .oneOf("type", "查询数据类型", "lore", "relations", "timeline")
                                .id("entryId", "type=lore 时可选：传入则返回该条设定完整详情（含 detail）")
                                .oneOf("kind", "type=lore 列表过滤：设定类型", "character", "location", "faction", "item", "rule")
                                .oneOf("track", "type=timeline 过滤：故事线", "main", "sub", "hidden", "flashback")
                                .required("workId", "type")
                                .build(),
                        this::queryWorldData),

                new ScribeMcpToolSpec(
                        "save_world_data",
                        "保存设定条目、关系边或时间线事件",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.LORE_WRITE,
                        "统一的世界观写入工具：按 type 写入不同实体——"
                                + "1) type=lore：新建或更新设定条目（传 entryId 为更新，需 kind/name）；"
                                + "2) type=relation：在同作品两个设定条目间新建有向关系边（需 sourceId/targetId/label/category）；"
                                + "3) type=timeline_event：新建或更新剧情时间线事件（传 eventId 为更新，需 timeLabel/title/track）。",
                        "所有跨实体引用（sourceId/targetId/chapterId/loreIds）均自动校验同作品归属。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .oneOf("type", "写入实体类型", "lore", "relation", "timeline_event")
                                .id("entryId", "type=lore 可选：设定条目ID（不传为新建，传入为更新）")
                                .oneOf("kind", "type=lore 必填：设定类型", "character", "location", "faction", "item", "rule")
                                .string("name", "type=lore 必填：设定名称（作品内唯一）")
                                .strings("aliases", "type=lore 可选：别名列表")
                                .string("summary", "type=lore 或 timeline_event 可选：概述/事件经过")
                                .string("detail", "type=lore 可选：详细设定（Markdown）")
                                .strings("tags", "type=lore 可选：标签列表")
                                .bool("pinned", "type=lore 可选：是否固定为 AI 默认上下文")
                                .id("sourceId", "type=relation 必填：源设定条目ID")
                                .id("targetId", "type=relation 必填：目标设定条目ID")
                                .string("label", "type=relation 必填：关系标签，如：师徒 / 旧识 / 宿敌")
                                .oneOf("category", "type=relation 必填：关系语义类别", "ally", "rival", "secret", "belong", "other")
                                .string("note", "type=relation 可选：关系备注或伏笔说明")
                                .id("eventId", "type=timeline_event 可选：事件ID（不传为新建，传入为更新）")
                                .string("timeLabel", "type=timeline_event 必填：故事内时间标签")
                                .string("title", "type=timeline_event 必填：事件标题")
                                .oneOf("track", "type=timeline_event 必填：所属故事线", "main", "sub", "hidden", "flashback")
                                .id("chapterId", "type=timeline_event 可选：关联章节ID")
                                .ids("loreIds", "type=timeline_event 可选：涉及设定条目ID列表")
                                .required("workId", "type")
                                .build(),
                        args -> saveWorldData(args, ctx))
        );
    }

    /**
     * 路由世界观只读查询
     *
     * @param args 工具入参
     * @return 查询结果
     */
    private Object queryWorldData(ScribeMcpToolArgs args) {
        Long workId = args.id("workId");
        String type = args.requiredString("type");
        return switch (type) {
            case "lore" -> {
                Long entryId = args.optionalId("entryId");
                yield entryId != null
                        ? loreService.detail(workId, entryId)
                        : loreService.list(workId, args.string("kind"));
            }
            case "relations" -> relationService.list(workId);
            case "timeline" -> {
                String track = args.string("track");
                var events = timelineService.list(workId);
                yield !StringUtils.hasText(track)
                        ? events
                        : events.stream().filter(ev -> track.equals(ev.getTrack())).toList();
            }
            default -> throw new IllegalArgumentException("不支持的 type: " + type + "，请传 lore / relations / timeline");
        };
    }

    /**
     * 路由世界观写入操作
     *
     * @param args 工具入参
     * @param ctx  工具上下文
     * @return 保存结果视图
     */
    private Object saveWorldData(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        Long workId = args.id("workId");
        String type = args.requiredString("type");
        return switch (type) {
            case "lore" -> saveLore(workId, args, ctx);
            case "relation" -> {
                LoreRelationSaveRequest req = new LoreRelationSaveRequest();
                req.setSourceId(args.id("sourceId"));
                req.setTargetId(args.id("targetId"));
                req.setLabel(args.requiredString("label"));
                req.setCategory(args.requiredString("category"));
                req.setNote(args.string("note"));
                ctx.validate(req);
                yield relationService.create(workId, req);
            }
            case "timeline_event" -> saveTimelineEvent(workId, args, ctx);
            default -> throw new IllegalArgumentException("不支持的 type: " + type + "，请传 lore / relation / timeline_event");
        };
    }

    /**
     * 新建或更新设定条目
     *
     * @param workId 作品ID
     * @param args   工具入参
     * @param ctx    工具上下文
     * @return 设定视图
     */
    private Object saveLore(Long workId, ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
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
     * @param workId 作品ID
     * @param args   工具入参
     * @param ctx    工具上下文
     * @return 时间线事件视图
     */
    private Object saveTimelineEvent(Long workId, ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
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
