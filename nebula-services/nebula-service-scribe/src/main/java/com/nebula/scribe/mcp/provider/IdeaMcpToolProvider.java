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
                        "查询灵感池列表或单条灵感详情",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "只读查询作者的灵感池：传入 ideaId 时返回单条灵感完整详情（含全部孵化追记与转正记录）；"
                                + "不传 ideaId 时支持按 workId、standalone（仅独立脑洞）、maturity、kind、status 与 keyword 过滤。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("ideaId", "可选：传入单条灵感 ID 时返回该条详情")
                                .id("workId", "可选：按归属作品 ID 过滤")
                                .bool("standalone", "可选：为 true 且未传 workId 时，仅返回未绑定作品的独立脑洞")
                                .oneOf("maturity", "可选：按成熟度过滤", "seed", "clue", "scene", "ready")
                                .oneOf("kind", "可选：按灵感类型过滤", "premise", "plot", "character", "dialogue", "world", "memo")
                                .oneOf("status", "可选：按状态过滤", "active", "used", "archived")
                                .string("keyword", "可选：关键词搜索（匹配标题、正文、标签与追记）")
                                .build(),
                        this::queryIdeas),

                new ScribeMcpToolSpec(
                        "save_idea",
                        "记录、孵化、合并或转正灵感",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.CHAPTER_WRITE,
                        "统一的灵感池写入工具，按 action 区分意图（默认 save）："
                                + "1) action=save：不传 ideaId 时零摩擦新建一条灵感（仅 content 必填，workId 可留空作独立脑洞），传 ideaId 时局部更新；"
                                + "2) action=append_note：给 ideaId 追加孵化追记或 AI 追问（noteContent，可选 autoAdvance=true 顺带推进成熟度）；"
                                + "3) action=advance：将 ideaId 成熟度推进一级（seed→clue→scene→ready）；"
                                + "4) action=nudge：为 ideaId 生成一句启发式追问并写入孵化记录；"
                                + "5) action=merge：将 2 条及以上 sourceIds 碰撞合并为一条新灵感；"
                                + "6) action=record_promotion：在完成建书/存设定/记伏笔/建大纲章后，为 ideaId 记录转正去向并标为已采用。",
                        "所有操作均按当前作者严格隔离，不提供删除工具。",
                        ScribeMcpInputSchema.object()
                                .oneOf("action", "写入动作（默认 save）",
                                        "save", "append_note", "advance", "nudge", "merge", "record_promotion")
                                .id("ideaId", "灵感 ID（更新、追记、推进、追问、记录转正时必填）")
                                .id("workId", "可选：归属作品 ID（留空表示独立脑洞）")
                                .bool("clearWorkId", "action=save 更新时可选：为 true 表示解除作品绑定改为独立脑洞")
                                .string("title", "可选：简短标题")
                                .string("content", "action=save 新建或 action=merge 时必填：灵感正文")
                                .oneOf("kind", "可选：灵感类型（新建留空自动推断）",
                                        "premise", "plot", "character", "dialogue", "world", "memo")
                                .oneOf("maturity", "可选：四级成熟度（新建默认 seed，合并默认 scene）",
                                        "seed", "clue", "scene", "ready")
                                .oneOf("status", "action=save 更新时可选：状态", "active", "used", "archived")
                                .strings("tags", "可选：标签列表")
                                .bool("pinned", "可选：是否置顶")
                                .string("noteContent", "action=append_note 必填：追记或追问正文")
                                .oneOf("noteRole", "action=append_note 可选：记录角色（默认 user）", "user", "ai_prompt")
                                .bool("autoAdvance", "action=append_note 可选：追加后是否推进一级成熟度")
                                .ids("sourceIds", "action=merge 必填：参与碰撞的来源灵感 ID 列表（至少 2 条）")
                                .bool("archiveSources", "action=merge 可选：合并后是否归档原碎片（默认 true）")
                                .oneOf("targetType", "action=record_promotion 必填：转正目标类型",
                                        "work", "lore", "foreshadowing", "chapter")
                                .string("targetId", "action=record_promotion 必填：转正生成的目标实体 ID")
                                .string("targetLabel", "action=record_promotion 必填：转正生成的目标标题/名称")
                                .string("workTitle", "action=record_promotion 可选：目标作品名称")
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
