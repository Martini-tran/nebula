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
     * 注册剧情上传域 MCP 工具（仅保留整包事务导入；纯章节批量上传已收敛至 save_chapter）
     *
     * @param ctx MCP 公共上下文
     * @return 工具规范列表
     */
    @Override
    public List<ScribeMcpToolSpec> provide(ScribeMcpToolContext ctx) {
        ScribeMcpInputSchema chapterItemSchema = ScribeMcpInputSchema.object()
                .string("title", "章名")
                .string("synopsis", "梗概")
                .oneOf("status", "状态", "outline", "drafting", "revising", "done")
                .string("content", "正文")
                .required("title");

        ScribeMcpInputSchema volumeItemSchema = ScribeMcpInputSchema.object()
                .string("title", "卷名")
                .string("synopsis", "卷梗概")
                .arrayOfObjects("chapters", "卷内章节", chapterItemSchema);

        ScribeMcpInputSchema loreItemSchema = ScribeMcpInputSchema.object()
                .oneOf("kind", "类型", "character", "location", "faction", "item", "rule")
                .string("name", "名称(作品内唯一)")
                .strings("aliases", "别名")
                .string("summary", "概述")
                .string("detail", "详细设定Markdown")
                .strings("tags", "标签")
                .bool("pinned", "常驻AI上下文")
                .required("kind", "name");

        ScribeMcpInputSchema relationItemSchema = ScribeMcpInputSchema.object()
                .string("sourceName", "源设定名")
                .string("targetName", "目标设定名")
                .string("label", "关系标签")
                .oneOf("category", "类别", "ally", "rival", "secret", "belong", "other")
                .string("note", "备注")
                .required("sourceName", "targetName", "label", "category");

        ScribeMcpInputSchema timelineItemSchema = ScribeMcpInputSchema.object()
                .string("timeLabel", "时间标签")
                .string("title", "节点标题")
                .string("summary", "事件经过")
                .oneOf("track", "故事线", "main", "sub", "hidden", "flashback")
                .string("chapterTitle", "关联章名")
                .strings("loreNames", "涉及设定名")
                .required("timeLabel", "title", "track");

        ScribeMcpInputSchema voiceItemSchema = ScribeMcpInputSchema.object()
                .string("characterName", "角色名")
                .string("voiceTone", "声线")
                .number("speakingRate", "语速(默认4.5)", 1.5, 10.0)
                .string("emotionStyle", "情绪基调")
                .string("ttsVoiceId", "TTS音色ID")
                .string("sampleNote", "备注")
                .required("characterName", "voiceTone");

        ScribeMcpInputSchema workItemSchema = ScribeMcpInputSchema.object()
                .string("title", "书名")
                .string("summary", "简介")
                .string("logline", "一句话冲突")
                .string("intro", "详介")
                .oneOf("audience", "频向", "male", "female", "general")
                .string("genre", "题材")
                .strings("tags", "标签")
                .strings("protagonists", "主角")
                .integer("targetWordCount", "目标字数", 1000, 100_000_000)
                .required("title");

        ScribeMcpInputSchema styleBibleSchema = ScribeMcpInputSchema.object()
                .string("style", "画风")
                .string("aspectRatio", "画幅如9:16")
                .string("paletteNote", "色彩光影")
                .string("cameraLanguage", "镜头质感")
                .string("stylePrompt", "全局正向词")
                .string("negativePrompt", "全局负向词")
                .required("style", "aspectRatio");

        return List.of(
                new ScribeMcpToolSpec(
                        "upload_plot_package",
                        "一键上传完整剧情包",
                        ScribeMcpToolKind.ADD,
                        ScribeMcpScopes.CHAPTER_WRITE,
                        "单事务导入整套剧情：可选新建作品或追加到 workId，一次写入分卷、章节、设定、关系网、时间线、画风与音色（均可用中文名称/章名互引）。纯推章节请用 save_chapter。",
                        "单事务执行；增量导入默认复用同名设定，overwriteExisting=true 才覆盖。",
                        ScribeMcpInputSchema.object()
                                .id("workId", "目标作品ID(留空按work新建)")
                                .nestedObject("work", "新建作品信息", workItemSchema)
                                .bool("overwriteExisting", "是否覆盖同名设定与章节，默认false")
                                .arrayOfObjects("volumes", "分卷及章节", volumeItemSchema)
                                .arrayOfObjects("chapters", "平铺章节", chapterItemSchema)
                                .arrayOfObjects("lore", "设定列表", loreItemSchema)
                                .arrayOfObjects("relations", "关系边列表", relationItemSchema)
                                .arrayOfObjects("timeline", "时间线列表", timelineItemSchema)
                                .nestedObject("styleBible", "可选画风圣经", styleBibleSchema)
                                .arrayOfObjects("voices", "可选角色音色", voiceItemSchema)
                                .build(),
                        args -> uploadPlotPackage(args, ctx))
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
}
