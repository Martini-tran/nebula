package com.nebula.scribe.mcp.provider;

import com.nebula.scribe.dto.ChapterMemorySaveRequest;
import com.nebula.scribe.dto.EntityStateSaveRequest;
import com.nebula.scribe.dto.ForeshadowingSaveRequest;
import com.nebula.scribe.dto.WritingStyleSaveRequest;
import com.nebula.scribe.mcp.spi.ScribeMcpInputSchema;
import com.nebula.scribe.mcp.spi.ScribeMcpScopes;
import com.nebula.scribe.mcp.spi.ScribeMcpToolArgs;
import com.nebula.scribe.mcp.spi.ScribeMcpToolContext;
import com.nebula.scribe.mcp.spi.ScribeMcpToolKind;
import com.nebula.scribe.mcp.spi.ScribeMcpToolProvider;
import com.nebula.scribe.mcp.spi.ScribeMcpToolSpec;
import com.nebula.scribe.service.ScribeMemoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 长篇小说 4 层记忆 MCP 工具扩展提供者
 * 1. 通过 {@link ScribeMcpToolProvider} SPI 自动挂载至写作台 MCP 服务端与前台目录接口
 * 2. 提供写入前一键拉取 L0+L1+L2+L3 记忆包（{@code get_writing_context}）、检索前文细节及回写记忆卡/伏笔/实体状态能力
 *
 * @date: 2026-12-26 18:12:00
 * @author xiangqian
 */
@Component
@RequiredArgsConstructor
public class MemoryMcpToolProvider implements ScribeMcpToolProvider {

    /**
     * 作品 4 层记忆业务服务
     */
    private final ScribeMemoryService memoryService;

    /**
     * 返回分组唯一标识
     *
     * @return 分组标识
     */
    @Override
    public String groupId() {
        return "memory";
    }

    /**
     * 返回分组中文名称
     *
     * @return 分组名称
     */
    @Override
    public String groupName() {
        return "长篇小说记忆系统";
    }

    /**
     * 返回分组用途概述
     *
     * @return 分组说明
     */
    @Override
    public String groupDescription() {
        return "维护 L0 文风硬规则、L1 单章记忆卡、L2 伏笔账本与角色状态快照，以及可插拔升级 RAG 的 L3 细节召回。";
    }

    /**
     * 返回分组排序优先级（排在本地剧情上传与世界观之间）
     *
     * @return 排序值
     */
    @Override
    public int order() {
        return 25;
    }

    /**
     * 注册长篇小说记忆域全部 MCP 工具
     *
     * @param ctx MCP 公共上下文
     * @return 工具规范列表
     */
    @Override
    public List<ScribeMcpToolSpec> provide(ScribeMcpToolContext ctx) {
        return List.of(
                new ScribeMcpToolSpec(
                        "get_writing_context",
                        "获取 4 层写作记忆上下文包",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "写新章或续写前调一次即可自动拼装：L0 文风硬规则与固定设定 + L1 近期单章记忆卡与上章衔接尾段 + "
                                + "L2 未回收伏笔与角色/实体最新状态快照 + L3 场景相关细节召回，并附带可直接注入的 Markdown 提示块。",
                        "只读聚合接口，底层 L3 召回器支持 Milvus 混合 RAG（向量+关键词 RRF 融合）与零依赖关键词降级，并支持按 tokenBudget 动态裁剪。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("chapterId", "可选当前聚焦章节ID（精准截断前序记忆防剧透）")
                                .string("sceneHint", "可选本场/本章剧情意图或关键词，驱动 L3 召回")
                                .ids("focusLoreIds", "可选本场出场角色或关键物品设定ID列表")
                                .integer("maxRecallHits", "L3 最多召回条数，默认 6", 1, 20)
                                .integer("tokenBudget", "可选上下文最大 Token 预算（如 3000），超出时按 L0>L2>L1>L3 优先级裁剪", 400, 32000)
                                .required("workId")
                                .build(),
                        args -> memoryService.assembleWritingContext(
                                args.id("workId"),
                                args.optionalId("chapterId"),
                                args.string("sceneHint"),
                                args.idList("focusLoreIds"),
                                args.optionalInt("maxRecallHits"),
                                args.optionalInt("tokenBudget"))),

                new ScribeMcpToolSpec(
                        "search_work_memory",
                        "检索全书长期记忆与前文细节",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "在单章记忆卡、伏笔账本、角色状态、设定详情与历史章节正文中检索相关细节，返回按相关度排序的片段列表。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .string("query", "检索关键词或问题描述（如：断刀刻痕、柳三娘撒谎）")
                                .ids("focusLoreIds", "可选关联设定条目ID列表")
                                .integer("limit", "最多返回条数，默认 8", 1, 30)
                                .required("workId")
                                .build(),
                        args -> memoryService.searchMemory(
                                args.id("workId"),
                                args.string("query"),
                                args.idList("focusLoreIds"),
                                args.optionalInt("limit") != null ? args.optionalInt("limit") : 8)),

                new ScribeMcpToolSpec(
                        "save_writing_style",
                        "保存 L0 文风与硬规则记忆",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.LORE_WRITE,
                        "配置作品的常驻叙事视角、语言基调、断章节奏、忌讳词红线与补充写作提示词，防止长篇写作语气跑偏。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .string("pov", "叙事视角与人称规范")
                                .string("tenseAndTone", "语言基调与文风要求")
                                .string("pacingRule", "节奏与章末断章规范")
                                .strings("tabooRules", "忌讳词与世界观红线列表")
                                .string("promptRules", "补充常驻写作约束")
                                .required("workId")
                                .build(),
                        args -> {
                            WritingStyleSaveRequest req = new WritingStyleSaveRequest();
                            req.setPov(args.string("pov"));
                            req.setTenseAndTone(args.string("tenseAndTone"));
                            req.setPacingRule(args.string("pacingRule"));
                            req.setTabooRules(args.stringList("tabooRules"));
                            req.setPromptRules(args.string("promptRules"));
                            ctx.validate(req);
                            return memoryService.saveWritingStyle(args.id("workId"), req);
                        }),

                new ScribeMcpToolSpec(
                        "save_chapter_memory",
                        "保存 L1 单章记忆卡",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.CHAPTER_WRITE,
                        "写完或上传章节后沉淀该章核心剧情摘要、关键转折、出场角色与章尾悬念钩子，供后续章节滑动窗口引用。",
                        "自动记录当前章节修订号，便于在正文改动后识别过期记忆卡。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("chapterId", "章节ID")
                                .string("summary", "本章核心剧情摘要（建议 150~400 字）")
                                .strings("keyEvents", "关键事实与转折列表")
                                .ids("featuredLoreIds", "出场人物/场景/道具设定ID列表")
                                .string("endingHook", "章尾状态与悬念钩子")
                                .required("workId", "chapterId", "summary")
                                .build(),
                        args -> {
                            ChapterMemorySaveRequest req = new ChapterMemorySaveRequest();
                            req.setSummary(args.requiredString("summary"));
                            req.setKeyEvents(args.stringList("keyEvents"));
                            req.setFeaturedLoreIds(args.idList("featuredLoreIds"));
                            req.setEndingHook(args.string("endingHook"));
                            ctx.validate(req);
                            return memoryService.saveChapterMemory(args.id("workId"), args.id("chapterId"), req);
                        }),

                new ScribeMcpToolSpec(
                        "save_foreshadowing",
                        "登记或更新 L2 伏笔账本",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.LORE_WRITE,
                        "不传 foreshadowingId 时登记一条新埋伏笔；传入 foreshadowingId 时更新详情、回收提示或标为已回收（paid_off）。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("foreshadowingId", "伏笔ID（不传为新建，传入为更新）")
                                .string("title", "伏笔简短标题")
                                .string("detail", "伏笔内容与埋设细节")
                                .oneOf("status", "回收状态", "open", "paid_off", "abandoned")
                                .oneOf("priority", "重要度", "high", "medium", "low")
                                .id("plantedChapterId", "首次埋设章节ID")
                                .id("payoffChapterId", "实际回收章节ID")
                                .string("payoffHint", "计划回收时机或方向提示")
                                .ids("relatedLoreIds", "关联人物/道具设定ID列表")
                                .required("workId", "title", "detail")
                                .build(),
                        args -> saveForeshadowing(args, ctx)),

                new ScribeMcpToolSpec(
                        "save_entity_state",
                        "更新 L2 角色或实体最新状态快照",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.LORE_WRITE,
                        "记录指定人物、道具或势力截至最新章节的位置、伤势/修为/完好度、持有物品、目标与秘密知情边界，彻底杜绝吃书。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .id("loreEntryId", "设定条目ID（人物/物品/势力）")
                                .id("asOfChapterId", "截至哪一章的状态快照")
                                .string("currentLocation", "当前所处位置或归属地")
                                .string("statusSummary", "当前最新核心状态描述")
                                .strings("possessions", "当前持有关键物品或线索列表")
                                .string("activeGoals", "当前阶段核心目标或动机")
                                .string("secretKnowledge", "已知或未知的关键秘密边界")
                                .required("workId", "loreEntryId", "statusSummary")
                                .build(),
                        args -> {
                            EntityStateSaveRequest req = new EntityStateSaveRequest();
                            req.setAsOfChapterId(args.optionalId("asOfChapterId"));
                            req.setCurrentLocation(args.string("currentLocation"));
                            req.setStatusSummary(args.requiredString("statusSummary"));
                            req.setPossessions(args.stringList("possessions"));
                            req.setActiveGoals(args.string("activeGoals"));
                            req.setSecretKnowledge(args.string("secretKnowledge"));
                            ctx.validate(req);
                            return memoryService.saveEntityState(args.id("workId"), args.id("loreEntryId"), req);
                        }),

                new ScribeMcpToolSpec(
                        "reindex_work_memory",
                        "全量重建作品 L3 向量索引",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.LORE_WRITE,
                        "将该作品下全部章节正文、单章记忆卡、设定条目、伏笔账本与实体状态快照重新切块并向量化写入 Milvus，用于存量作品回填或切换 Embedding 模型后重建。",
                        "需启用 nebula.ai.embedding 与 nebula.ai.milvus；未启用时返回 available=false 并继续使用 keyword 降级模式。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .required("workId")
                                .build(),
                        args -> memoryService.reindexWorkMemory(args.id("workId")))
        );
    }

    /**
     * 新建或更新伏笔账本条目
     *
     * @param args 工具入参
     * @param ctx  工具上下文
     * @return 伏笔视图
     */
    private Object saveForeshadowing(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        Long workId = args.id("workId");
        Long id = args.optionalId("foreshadowingId");
        ForeshadowingSaveRequest req = new ForeshadowingSaveRequest();
        req.setTitle(args.requiredString("title"));
        req.setDetail(args.requiredString("detail"));
        req.setStatus(args.string("status"));
        req.setPriority(args.string("priority"));
        req.setPlantedChapterId(args.optionalId("plantedChapterId"));
        req.setPayoffChapterId(args.optionalId("payoffChapterId"));
        req.setPayoffHint(args.string("payoffHint"));
        req.setRelatedLoreIds(args.idList("relatedLoreIds"));
        ctx.validate(req);
        if (id == null) {
            return memoryService.createForeshadowing(workId, req);
        }
        return memoryService.updateForeshadowing(workId, id, req);
    }
}
