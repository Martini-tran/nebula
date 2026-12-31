package com.nebula.scribe.mcp.provider;

import com.nebula.scribe.dto.IdeaCreateRequest;
import com.nebula.scribe.dto.IdeaMergeRequest;
import com.nebula.scribe.dto.IdeaNoteAppendRequest;
import com.nebula.scribe.dto.IdeaPromotionRecordRequest;
import com.nebula.scribe.dto.IdeaUpdateRequest;
import com.nebula.scribe.mcp.spi.ScribeMcpInputSchema;
import com.nebula.scribe.mcp.spi.ScribeMcpScopes;
import com.nebula.scribe.mcp.spi.ScribeMcpToolArgs;
import com.nebula.scribe.mcp.spi.ScribeMcpToolContext;
import com.nebula.scribe.mcp.spi.ScribeMcpToolKind;
import com.nebula.scribe.mcp.spi.ScribeMcpToolProvider;
import com.nebula.scribe.mcp.spi.ScribeMcpToolSpec;
import com.nebula.scribe.service.ScribeIdeaService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 灵感池与创作随笔 MCP 工具提供者（意图级收敛版）
 * 1. 通过 {@code query_ideas} 统一承接灵感列表筛选（含独立脑洞与作品归属）与单条详情查询
 * 2. 通过 {@code save_idea} 统一承接零摩擦捕获、编辑、成熟度推进、孵化追记、AI 追问、碰撞合并与转正记录
 *
 * @date: 2026-12-31 15:46:00
 * @author xiangqian
 */
@Component
@RequiredArgsConstructor
public class IdeaMcpToolProvider implements ScribeMcpToolProvider {

    /**
     * 灵感池业务服务
     */
    private final ScribeIdeaService ideaService;

    /**
     * 返回分组唯一标识
     *
     * @return 分组标识
     */
    @Override
    public String groupId() {
        return "ideas";
    }

    /**
     * 返回分组展示名称
     *
     * @return 分组名称
     */
    @Override
    public String groupName() {
        return "灵感池与构思孵化";
    }

    /**
     * 返回分组说明
     *
     * @return 分组用途描述
     */
    @Override
    public String groupDescription() {
        return "承接从 0 到 1 的小说创作想法：支持不绑定作品的独立脑洞与作品内灵感，记录四级成熟度（种子→线索→场景→可写）、孵化追记、碰撞合并与转正去向。";
    }

    /**
     * 返回分组排序优先级（位于作品写作之前，方便头脑风暴阶段快速发现）
     *
     * @return 排序值
     */
    @Override
    public int order() {
        return 5;
    }

    /**
     * 注册灵感池域 2 个意图级 MCP 工具
     *
     * @param ctx MCP 公共上下文
     * @return 工具规范列表
     */
    @Override
    public List<ScribeMcpToolSpec> provide(ScribeMcpToolContext ctx) {
        return List.of(
                new ScribeMcpToolSpec(
                        "query_ideas",
                        "查询灵感池列表或单条详情",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "传 ideaId 返回单条详情（含追记与转正记录）；否则按 workId/standalone/maturity/kind/status/keyword 筛选灵感列表。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("ideaId", "单条灵感ID")
                                .id("workId", "归属作品ID")
                                .bool("standalone", "仅查独立脑洞")
                                .oneOf("maturity", "成熟度", "seed", "clue", "scene", "ready")
                                .oneOf("kind", "类型", "premise", "plot", "character", "dialogue", "world", "memo")
                                .oneOf("status", "状态", "active", "used", "archived")
                                .string("keyword", "关键词")
                                .build(),
                        this::queryIdeas),

                new ScribeMcpToolSpec(
                        "save_idea",
                        "记录、孵化、合并或转正灵感",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.CHAPTER_WRITE,
                        "按 action 操作（默认 save）：save 新建/更新（workId 留空作独立脑洞）；append_note 追加追记；advance 推进成熟度；nudge 生成AI追问；merge 合并多条灵感；record_promotion 记录转正去向。",
                        "按作者严格隔离，无删除操作。",
                        ScribeMcpInputSchema.object()
                                .oneOf("action", "操作(默认save)",
                                        "save", "append_note", "advance", "nudge", "merge", "record_promotion")
                                .id("ideaId", "灵感ID")
                                .id("workId", "归属作品ID(留空独立脑洞)")
                                .bool("clearWorkId", "解除作品绑定")
                                .string("title", "标题")
                                .string("content", "灵感正文(新建/合并必填)")
                                .oneOf("kind", "类型(留空自动推断)",
                                        "premise", "plot", "character", "dialogue", "world", "memo")
                                .oneOf("maturity", "成熟度", "seed", "clue", "scene", "ready")
                                .oneOf("status", "状态", "active", "used", "archived")
                                .strings("tags", "标签")
                                .bool("pinned", "是否置顶")
                                .string("noteContent", "append_note正文")
                                .oneOf("noteRole", "记录角色", "user", "ai_prompt")
                                .bool("autoAdvance", "追记时推进成熟度")
                                .ids("sourceIds", "merge来源ID列表(≥2条)")
                                .bool("archiveSources", "合并后归档原碎片，默认true")
                                .oneOf("targetType", "转正类型", "work", "lore", "foreshadowing", "chapter")
                                .string("targetId", "转正目标ID")
                                .string("targetLabel", "转正目标名称")
                                .string("workTitle", "目标作品名")
                                .build(),
                        args -> saveIdea(args, ctx))
        );
    }

    /**
     * 执行灵感池只读查询
     *
     * @param args 工具入参
     * @return 单条详情或列表结果
     */
    private Object queryIdeas(ScribeMcpToolArgs args) {
        Long ideaId = args.optionalId("ideaId");
        if (ideaId != null) {
            return ideaService.detail(ideaId);
        }
        return ideaService.list(
                args.optionalId("workId"),
                args.optionalBool("standalone"),
                args.string("maturity"),
                args.string("kind"),
                args.string("status"),
                args.string("keyword")
        );
    }

    /**
     * 路由灵感池各类写入操作
     *
     * @param args 工具入参
     * @param ctx  公共上下文（Bean Validation 校验）
     * @return 操作后的灵感视图
     */
    private Object saveIdea(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        String action = StringUtils.hasText(args.string("action")) ? args.string("action").trim() : "save";
        return switch (action) {
            case "save" -> handleSave(args, ctx);
            case "append_note" -> {
                Long ideaId = args.id("ideaId");
                IdeaNoteAppendRequest req = new IdeaNoteAppendRequest();
                req.setRole(args.string("noteRole"));
                req.setContent(args.requiredString("noteContent"));
                req.setAutoAdvance(args.optionalBool("autoAdvance"));
                ctx.validate(req);
                yield ideaService.appendNote(ideaId, req);
            }
            case "advance" -> ideaService.advanceMaturity(args.id("ideaId"));
            case "nudge" -> ideaService.nudge(args.id("ideaId"));
            case "merge" -> {
                IdeaMergeRequest req = new IdeaMergeRequest();
                req.setSourceIds(args.idList("sourceIds"));
                req.setTitle(args.string("title"));
                req.setContent(args.requiredString("content"));
                req.setKind(args.string("kind"));
                req.setMaturity(args.string("maturity"));
                req.setWorkId(args.optionalId("workId"));
                req.setArchiveSources(args.optionalBool("archiveSources"));
                ctx.validate(req);
                yield ideaService.merge(req);
            }
            case "record_promotion" -> {
                Long ideaId = args.id("ideaId");
                IdeaPromotionRecordRequest req = new IdeaPromotionRecordRequest();
                req.setTargetType(args.requiredString("targetType"));
                req.setTargetId(args.requiredString("targetId"));
                req.setTargetLabel(args.requiredString("targetLabel"));
                req.setWorkId(args.optionalId("workId"));
                req.setWorkTitle(args.string("workTitle"));
                ctx.validate(req);
                yield ideaService.recordPromotion(ideaId, req);
            }
            default -> throw new IllegalArgumentException(
                    "不支持的 action: " + action + "，请传 save / append_note / advance / nudge / merge / record_promotion");
        };
    }

    /**
     * 处理新建或局部更新灵感
     *
     * @param args 工具入参
     * @param ctx  公共上下文
     * @return 保存后的灵感视图
     */
    private Object handleSave(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        Long ideaId = args.optionalId("ideaId");
        if (ideaId == null) {
            IdeaCreateRequest req = new IdeaCreateRequest();
            req.setTitle(args.string("title"));
            req.setContent(args.requiredString("content"));
            req.setKind(args.string("kind"));
            req.setMaturity(args.string("maturity"));
            req.setWorkId(args.optionalId("workId"));
            req.setTags(args.stringList("tags"));
            req.setPinned(args.optionalBool("pinned"));
            ctx.validate(req);
            return ideaService.create(req);
        }
        IdeaUpdateRequest req = new IdeaUpdateRequest();
        if (args.has("title")) {
            req.setTitle(args.string("title") == null ? "" : args.string("title"));
        }
        if (args.has("content")) {
            req.setContent(args.string("content"));
        }
        req.setKind(args.string("kind"));
        req.setMaturity(args.string("maturity"));
        req.setStatus(args.string("status"));
        req.setWorkId(args.optionalId("workId"));
        req.setClearWorkId(args.optionalBool("clearWorkId"));
        if (args.has("tags")) {
            req.setTags(args.stringList("tags"));
        }
        req.setPinned(args.optionalBool("pinned"));
        ctx.validate(req);
        return ideaService.update(ideaId, req);
    }
}
