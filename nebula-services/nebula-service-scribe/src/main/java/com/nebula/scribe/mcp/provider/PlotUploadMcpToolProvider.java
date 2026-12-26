package com.nebula.scribe.mcp.provider;

import com.nebula.scribe.mcp.dto.PlotPackageUploadRequest;
import com.nebula.scribe.mcp.service.ScribeMcpPlotService;
import com.nebula.scribe.mcp.spi.ScribeMcpInputSchema;
import com.nebula.scribe.mcp.spi.ScribeMcpScopes;
import com.nebula.scribe.mcp.spi.ScribeMcpToolArgs;
import com.nebula.scribe.mcp.spi.ScribeMcpToolContext;
import com.nebula.scribe.mcp.spi.ScribeMcpToolKind;
import com.nebula.scribe.mcp.spi.ScribeMcpToolProvider;
import com.nebula.scribe.mcp.spi.ScribeMcpToolSpec;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 本地 AI 剧情一键上传 MCP 工具提供者
 * 1. 面向「本地 AI 生成全套剧情与正文 → 上传至平台可视化查看」场景，提供单事务整包导入能力
 * 2. 支持按中文名称与章节标题自动解析关系网、时间线与音色关联，极大降低外部 Agent 调用次数
 *
 * @date: 2026-12-26 17:55:00
 * @author xiangqian
 */
@Component
@RequiredArgsConstructor
public class PlotUploadMcpToolProvider implements ScribeMcpToolProvider {

    /**
     * 复合剧情上传与事务编排服务
     */
    private final ScribeMcpPlotService plotService;

    /**
     * 返回分组唯一标识
     *
     * @return 分组标识
     */
    @Override
    public String groupId() {
        return "plot_upload";
    }

    /**
     * 返回分组展示名称
     *
     * @return 分组名称
     */
    @Override
    public String groupName() {
        return "本地 AI 剧情上传";
    }

    /**
     * 返回分组用途描述
     *
     * @return 分组说明
     */
    @Override
    public String groupDescription() {
        return "将本地 AI 生成的完整故事大纲、分卷章节、设定库、人物关系网、时间线与画风音色一键上传到平台进行可视化审阅。";
    }

    /**
     * 返回分组排序优先级
     *
     * @return 排序值
     */
    @Override
    public int order() {
        return 20;
    }

    /**
     * 注册剧情上传域全部 MCP 工具
     *
     * @param ctx MCP 公共上下文
     * @return 工具规范列表
     */
    @Override
    public List<ScribeMcpToolSpec> provide(ScribeMcpToolContext ctx) {
        ScribeMcpInputSchema chapterItemSchema = ScribeMcpInputSchema.object()
                .string("title", "章节标题")
                .string("synopsis", "本章梗概")
                .oneOf("status", "章节状态", "outline", "drafting", "revising", "done")
                .string("content", "章节正文（纯文本）")
                .required("title");

        ScribeMcpInputSchema volumeItemSchema = ScribeMcpInputSchema.object()
                .string("title", "分卷标题")
                .string("synopsis", "本卷梗概")
                .arrayOfObjects("chapters", "卷内有序章节列表", chapterItemSchema);

        ScribeMcpInputSchema loreItemSchema = ScribeMcpInputSchema.object()
                .oneOf("kind", "设定类型", "character", "location", "faction", "item", "rule")
                .string("name", "设定名称（作品内唯一，关系网与时间线按名称引用）")
                .strings("aliases", "别名列表")
                .string("summary", "一句话概述")
                .string("detail", "详细设定（Markdown）")
                .strings("tags", "标签列表")
                .bool("pinned", "是否固定到默认 AI 上下文")
                .required("kind", "name");

        ScribeMcpInputSchema relationItemSchema = ScribeMcpInputSchema.object()
                .string("sourceName", "源设定名称")
                .string("targetName", "目标设定名称")
                .string("label", "关系标签，如：师徒 / 仇敌 / 佩带")
                .oneOf("category", "关系类别", "ally", "rival", "secret", "belong", "other")
                .string("note", "关系备注或伏笔说明")
                .required("sourceName", "targetName", "label", "category");

        ScribeMcpInputSchema timelineItemSchema = ScribeMcpInputSchema.object()
                .string("timeLabel", "故事内时间标签，如：霜降夜 · 子时")
                .string("title", "剧情节点标题")
                .string("summary", "事件经过与因果备忘")
                .oneOf("track", "故事线", "main", "sub", "hidden", "flashback")
                .string("chapterTitle", "关联章节标题（自动匹配已有或本包新建章节）")
                .strings("loreNames", "涉及的人物、地点或道具名称列表")
                .required("timeLabel", "title", "track");

        ScribeMcpInputSchema voiceItemSchema = ScribeMcpInputSchema.object()
                .string("characterName", "角色设定名称")
                .string("voiceTone", "声线人设定位")
                .number("speakingRate", "基准语速（字/秒），默认 4.5", 1.5, 10.0)
                .string("emotionStyle", "情绪演艺基调")
                .string("ttsVoiceId", "TTS 音色ID")
                .string("sampleNote", "配音备注")
                .required("characterName", "voiceTone");

        ScribeMcpInputSchema workItemSchema = ScribeMcpInputSchema.object()
                .string("title", "作品标题")
                .string("summary", "一句话简介")
                .string("logline", "一句话立意/核心冲突")
                .string("intro", "作品详细简介")
                .oneOf("audience", "目标读者", "male", "female", "general")
                .string("genre", "题材类型")
                .strings("tags", "标签列表")
                .strings("protagonists", "主角名列表")
                .integer("targetWordCount", "目标总字数", 1000, 100_000_000)
                .required("title");

        ScribeMcpInputSchema styleBibleSchema = ScribeMcpInputSchema.object()
                .string("style", "全剧默认画风")
                .string("aspectRatio", "全剧画幅，如 9:16")
                .string("paletteNote", "色彩与光影基调")
                .string("cameraLanguage", "镜头质感描述")
                .string("stylePrompt", "全局正向画风词缀")
                .string("negativePrompt", "全局负向排除词")
                .required("style", "aspectRatio");

        return List.of(
                new ScribeMcpToolSpec(
                        "upload_plot_package",
                        "一键上传完整剧情包",
                        ScribeMcpToolKind.ADD,
                        ScribeMcpScopes.CHAPTER_WRITE,
                        "单次调用即可把本地 AI 生成的整套剧情内容上传到平台：可选新建作品或追加到已有 workId，一次写入分卷、章节正文、"
                                + "人物/地点/物品设定、关系网、时间线事件、画风圣经与角色音色。关系网与时间线直接传中文名称/章节标题，"
                                + "服务端自动解析真实 ID 并返回完整导入回执与平台预览路径。",
                        "整包运行在单一数据库事务内；向既有作品增量导入时，同名设定默认复用不覆盖（传 overwriteExisting=true 才覆盖）。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "目标作品ID（不传则根据 work 字段自动新建作品）")
                                .nestedObject("work", "新建作品元数据（未传 workId 时必填）", workItemSchema)
                                .bool("overwriteExisting", "是否覆盖既有同名设定与同名章节，默认 false")
                                .arrayOfObjects("volumes", "按分卷组织的章节结构", volumeItemSchema)
                                .arrayOfObjects("chapters", "平铺章节列表（无分卷或追加到作品末尾）", chapterItemSchema)
                                .arrayOfObjects("lore", "人物、地点、势力、物品与规则设定列表", loreItemSchema)
                                .arrayOfObjects("relations", "设定关系网边列表（按名称自动解析节点ID）", relationItemSchema)
                                .arrayOfObjects("timeline", "剧情时间线节点列表（按章节标题与设定名自动解析）", timelineItemSchema)
                                .nestedObject("styleBible", "可选全剧画风圣经配置", styleBibleSchema)
                                .arrayOfObjects("voices", "可选角色音色档案列表（按角色名称自动匹配）", voiceItemSchema)
                                .build(),
                        args -> uploadPlotPackage(args, ctx)),

                new ScribeMcpToolSpec(
                        "batch_upload_chapters",
                        "批量上传多章正文",
                        ScribeMcpToolKind.ADD,
                        ScribeMcpScopes.CHAPTER_WRITE,
                        "将本地 AI 批量生成的多个章节一次性上传到指定作品（可选指定分卷）。支持 updateByTitle=true 按章节标题增量更新已有草稿。",
                        "默认仅追加新章节；开启 updateByTitle=true 时仅更新标题精确命中的既有章节。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "目标作品ID")
                                .id("volumeId", "可选目标分卷ID")
                                .bool("updateByTitle", "是否按章节标题更新已有章节，默认 false")
                                .arrayOfObjects("chapters", "待上传章节列表（至少 1 章）", chapterItemSchema)
                                .required("workId", "chapters")
                                .build(),
                        args -> batchUploadChapters(args, ctx))
        );
    }

    /**
     * 解析参数并执行整包剧情上传（若开启细粒度权限，按实际传入模块动态校验对应 Scope）
     *
     * @param args 工具入参
     * @param ctx  工具上下文
     * @return 导入回执
     */
    private Object uploadPlotPackage(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        PlotPackageUploadRequest req = ctx.convert(args.raw(), PlotPackageUploadRequest.class);
        if (ctx.accessGuard().isScopeEnforced()) {
            boolean hasWorld = (req.getLore() != null && !req.getLore().isEmpty())
                    || (req.getRelations() != null && !req.getRelations().isEmpty())
                    || (req.getTimeline() != null && !req.getTimeline().isEmpty());
            if (hasWorld && !ctx.accessGuard().isGranted("upload_plot_package", ScribeMcpScopes.LORE_WRITE)) {
                throw new IllegalArgumentException("上传设定/关系/时间线需要授权范围 " + ScribeMcpScopes.LORE_WRITE);
            }
            boolean hasDrama = req.getStyleBible() != null
                    || (req.getVoices() != null && !req.getVoices().isEmpty());
            if (hasDrama && !ctx.accessGuard().isGranted("upload_plot_package", ScribeMcpScopes.DRAMA_WRITE)) {
                throw new IllegalArgumentException("上传画风圣经/角色音色需要授权范围 " + ScribeMcpScopes.DRAMA_WRITE);
            }
        }
        return plotService.uploadPlotPackage(req);
    }

    /**
     * 解析参数并执行批量章节上传
     *
     * @param args 工具入参
     * @param ctx  工具上下文
     * @return 批量上传回执
     */
    private Object batchUploadChapters(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        PlotPackageUploadRequest holder = ctx.convert(args.raw(), PlotPackageUploadRequest.class);
        return plotService.batchUploadChapters(
                args.id("workId"),
                args.optionalId("volumeId"),
                holder.getChapters(),
                args.bool("updateByTitle", false));
    }
}
