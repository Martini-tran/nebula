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
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 长篇小说 4 层记忆 MCP 工具扩展提供者（意图级收敛版）
 * 1. 提供写作前一键拉取 L0+L1+L2+L3 记忆包（{@code get_writing_context}）与长期记忆检索/重建索引（{@code search_work_memory}）
 * 2. 提供聚合回写工具 {@code save_work_memory}，写完章节后一次调用即可同步沉淀 L0 文风、L1 章节记忆卡、L2 伏笔账本与实体状态快照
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
     * 注册长篇小说记忆域 3 个意图级 MCP 工具
     *
     * @param ctx MCP 公共上下文
     * @return 工具规范列表
     */
    @Override
    public List<ScribeMcpToolSpec> provide(ScribeMcpToolContext ctx) {
        ScribeMcpInputSchema writingStyleSchema = ScribeMcpInputSchema.object()
                .string("pov", "叙事视角与人称规范")
                .string("tenseAndTone", "语言基调与文风要求")
                .string("pacingRule", "节奏与章末断章规范")
                .strings("tabooRules", "忌讳词与世界观红线列表")
                .string("promptRules", "补充常驻写作约束");

        ScribeMcpInputSchema chapterMemorySchema = ScribeMcpInputSchema.object()
                .id("chapterId", "章节ID")
                .string("summary", "本章核心剧情摘要（建议 150~400 字）")
                .strings("keyEvents", "关键事实与转折列表")
                .ids("featuredLoreIds", "出场人物/场景/道具设定ID列表")
                .string("endingHook", "章尾状态与悬念钩子")
                .required("chapterId", "summary");

        ScribeMcpInputSchema foreshadowingSchema = ScribeMcpInputSchema.object()
                .id("foreshadowingId", "伏笔ID（不传为新建，传入为更新）")
                .string("title", "伏笔简短标题")
                .string("detail", "伏笔内容与埋设细节")
                .oneOf("status", "回收状态", "open", "paid_off", "abandoned")
                .oneOf("priority", "重要度", "high", "medium", "low")
                .id("plantedChapterId", "首次埋设章节ID")
                .id("payoffChapterId", "实际回收章节ID")
                .string("payoffHint", "计划回收时机或方向提示")
                .ids("relatedLoreIds", "关联人物/道具设定ID列表")
                .required("title", "detail");

        ScribeMcpInputSchema entityStateSchema = ScribeMcpInputSchema.object()
                .id("loreEntryId", "设定条目ID（人物/物品/势力）")
                .id("asOfChapterId", "截至哪一章的状态快照")
                .string("currentLocation", "当前所处位置或归属地")
                .string("statusSummary", "当前最新核心状态描述")
                .strings("possessions", "当前持有关键物品或线索列表")
                .string("activeGoals", "当前阶段核心目标或动机")
                .string("secretKnowledge", "已知或未知的关键秘密边界")
                .required("loreEntryId", "statusSummary");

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
                        "检索全书长期记忆（支持按需重建向量索引）",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "在单章记忆卡、伏笔账本、角色状态、设定详情与历史章节正文中检索相关细节，返回按相关度排序的片段列表。"
                                + "传入 reindex=true 时先全量重建该作品 L3 Milvus 向量索引（不传 query 则仅执行重建）。",
                        null,
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .string("query", "检索关键词或问题描述（如：断刀刻痕、柳三娘撒谎）")
                                .ids("focusLoreIds", "可选关联设定条目ID列表")
                                .integer("limit", "最多返回条数，默认 8", 1, 30)
                                .bool("reindex", "是否先全量重建该作品 L3 向量索引，默认 false")
                                .required("workId")
                                .build(),
                        args -> {
                            Long workId = args.id("workId");
                            boolean reindex = args.bool("reindex", false);
                            String query = args.string("query");
                            if (reindex) {
                                Object reindexResult = memoryService.reindexWorkMemory(workId);
                                if (!StringUtils.hasText(query)) {
                                    return reindexResult;
                                }
                                Map<String, Object> out = new LinkedHashMap<>();
                                out.put("reindex", reindexResult);
                                out.put("hits", memoryService.searchMemory(
                                        workId, query, args.idList("focusLoreIds"),
                                        args.optionalInt("limit") != null ? args.optionalInt("limit") : 8));
                                return out;
                            }
                            return memoryService.searchMemory(
                                    workId,
                                    query,
                                    args.idList("focusLoreIds"),
                                    args.optionalInt("limit") != null ? args.optionalInt("limit") : 8);
                        }),

                new ScribeMcpToolSpec(
                        "save_work_memory",
                        "保存小说记忆（文风 / 章节记忆卡 / 伏笔 / 实体状态）",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.LORE_WRITE,
                        "统一的 4 层小说记忆回写工具：单次调用可任意组合写入 L0 文风硬规则（writingStyle）、L1 单章记忆卡（chapterMemory）、"
                                + "L2 伏笔账本列表（foreshadowings，不传 foreshadowingId 为新建、传入为更新）与 L2 角色/实体状态快照列表（entityStates）。"
                                + "写完一章后推荐一次调用完成全部记忆沉淀。",
                        "至少需提供 writingStyle、chapterMemory、foreshadowings 或 entityStates 中的一项。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "作品ID")
                                .nestedObject("writingStyle", "可选：L0 常驻文风与硬规则记忆", writingStyleSchema)
                                .nestedObject("chapterMemory", "可选：L1 单章记忆卡", chapterMemorySchema)
                                .arrayOfObjects("foreshadowings", "可选：L2 伏笔账本新增或更新列表", foreshadowingSchema)
                                .arrayOfObjects("entityStates", "可选：L2 角色/实体最新状态快照列表", entityStateSchema)
                                .required("workId")
                                .build(),
                        args -> saveWorkMemory(args, ctx))
        );
    }

    /**
     * 聚合保存 L0 文风、L1 章节记忆卡、L2 伏笔账本与 L2 实体状态快照
     *
     * @param args 工具入参
     * @param ctx  工具上下文
     * @return 各子项保存结果汇总
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> saveWorkMemory(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        Long workId = args.id("workId");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("workId", String.valueOf(workId));
        boolean anySaved = false;

        if (args.raw().get("writingStyle") instanceof Map<?, ?> styleRaw) {
            ScribeMcpToolArgs styleArgs = new ScribeMcpToolArgs((Map<String, Object>) styleRaw);
            WritingStyleSaveRequest req = new WritingStyleSaveRequest();
            req.setPov(styleArgs.string("pov"));
            req.setTenseAndTone(styleArgs.string("tenseAndTone"));
            req.setPacingRule(styleArgs.string("pacingRule"));
            req.setTabooRules(styleArgs.stringList("tabooRules"));
            req.setPromptRules(styleArgs.string("promptRules"));
            ctx.validate(req);
            out.put("writingStyle", memoryService.saveWritingStyle(workId, req));
            anySaved = true;
        }

        if (args.raw().get("chapterMemory") instanceof Map<?, ?> chRaw) {
            ScribeMcpToolArgs chArgs = new ScribeMcpToolArgs((Map<String, Object>) chRaw);
            ChapterMemorySaveRequest req = new ChapterMemorySaveRequest();
            req.setSummary(chArgs.requiredString("summary"));
            req.setKeyEvents(chArgs.stringList("keyEvents"));
            req.setFeaturedLoreIds(chArgs.idList("featuredLoreIds"));
            req.setEndingHook(chArgs.string("endingHook"));
            ctx.validate(req);
            out.put("chapterMemory", memoryService.saveChapterMemory(workId, chArgs.id("chapterId"), req));
            anySaved = true;
        }

        if (args.raw().get("foreshadowings") instanceof List<?> fsList && !fsList.isEmpty()) {
            List<Object> savedFs = new ArrayList<>(fsList.size());
            for (Object item : fsList) {
                if (!(item instanceof Map<?, ?> map)) {
                    continue;
                }
                ScribeMcpToolArgs fsArgs = new ScribeMcpToolArgs((Map<String, Object>) map);
                Long id = fsArgs.optionalId("foreshadowingId");
                ForeshadowingSaveRequest req = new ForeshadowingSaveRequest();
                req.setTitle(fsArgs.requiredString("title"));
                req.setDetail(fsArgs.requiredString("detail"));
                req.setStatus(fsArgs.string("status"));
                req.setPriority(fsArgs.string("priority"));
                req.setPlantedChapterId(fsArgs.optionalId("plantedChapterId"));
                req.setPayoffChapterId(fsArgs.optionalId("payoffChapterId"));
                req.setPayoffHint(fsArgs.string("payoffHint"));
                req.setRelatedLoreIds(fsArgs.idList("relatedLoreIds"));
                ctx.validate(req);
                savedFs.add(id == null
                        ? memoryService.createForeshadowing(workId, req)
                        : memoryService.updateForeshadowing(workId, id, req));
            }
            out.put("foreshadowings", savedFs);
            anySaved = true;
        }

        if (args.raw().get("entityStates") instanceof List<?> esList && !esList.isEmpty()) {
            List<Object> savedEs = new ArrayList<>(esList.size());
            for (Object item : esList) {
                if (!(item instanceof Map<?, ?> map)) {
                    continue;
                }
                ScribeMcpToolArgs esArgs = new ScribeMcpToolArgs((Map<String, Object>) map);
                EntityStateSaveRequest req = new EntityStateSaveRequest();
                req.setAsOfChapterId(esArgs.optionalId("asOfChapterId"));
                req.setCurrentLocation(esArgs.string("currentLocation"));
                req.setStatusSummary(esArgs.requiredString("statusSummary"));
                req.setPossessions(esArgs.stringList("possessions"));
                req.setActiveGoals(esArgs.string("activeGoals"));
                req.setSecretKnowledge(esArgs.string("secretKnowledge"));
                ctx.validate(req);
                savedEs.add(memoryService.saveEntityState(workId, esArgs.id("loreEntryId"), req));
            }
            out.put("entityStates", savedEs);
            anySaved = true;
        }

        if (!anySaved) {
            throw new IllegalArgumentException("请至少提供 writingStyle、chapterMemory、foreshadowings 或 entityStates 中的一项");
        }
        return out;
    }
}
