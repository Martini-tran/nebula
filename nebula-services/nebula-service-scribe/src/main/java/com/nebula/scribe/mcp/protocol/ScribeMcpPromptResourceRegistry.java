package com.nebula.scribe.mcp.protocol;

import com.nebula.scribe.mcp.service.ScribeMcpImagePreviewService;
import com.nebula.scribe.mcp.spi.ScribeMcpAccessGuard;
import com.nebula.scribe.mcp.spi.ScribeMcpScopes;
import com.nebula.scribe.mcp.spi.ScribeMcpToolContext;
import com.nebula.scribe.mcp.vo.ScribeMcpCatalogVO;
import com.nebula.scribe.service.ScribeCastingService;
import com.nebula.scribe.service.ScribeChapterService;
import com.nebula.scribe.service.ScribeImageService;
import com.nebula.scribe.service.ScribeLoreService;
import com.nebula.scribe.service.ScribePromptService;
import com.nebula.scribe.service.ScribeSkillService;
import com.nebula.scribe.service.ScribeVolumeService;
import com.nebula.scribe.service.ScribeWorkService;
import com.nebula.scribe.vo.LoreEntryVO;
import com.nebula.scribe.vo.ScribeSkillVO;
import com.nebula.scribe.vo.WorkDetailVO;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncPromptSpecification;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncResourceSpecification;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncResourceTemplateSpecification;
import io.modelcontextprotocol.spec.McpSchema;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 写作台 MCP 原生 Prompts 与只读 Resources 注册中心
 * 1. 将平台共享表 {@code ai_prompt} 中的 {@code scribe.*} 提示词及内置模板注册为 MCP 原生 {@code prompts/list} 与 {@code prompts/get}，支持 Claude / Cursor / Codex 通过斜杠指令直接呼出并实时渲染变量
 * 2. 注册静态只读资源（{@code scribe://capabilities}、{@code scribe://prompts}）与动态资源模板（{@code scribe://prompts/{promptCode}}、{@code scribe://works/{workId}/bible}），让客户端直接以只读上下文加载
 *
 * @date: 2026-12-27 23:25:00
 * @author xiangqian
 */
@Slf4j
@Component
public class ScribeMcpPromptResourceRegistry {

    /**
     * 静态资源 URI：平台能力、生图规范与多模态审图闭环说明
     */
    public static final String URI_CAPABILITIES = "scribe://capabilities";

    /**
     * 静态资源 URI：写作台公共提示词模板全量列表
     */
    public static final String URI_PROMPTS = "scribe://prompts";

    /**
     * 静态资源 URI：短剧制片规范技能全量列表（来源共享表 ai_skill）
     */
    public static final String URI_SKILLS = "scribe://skills";

    /**
     * 动态资源模板 URI：按编码读取单条提示词模板正文与变量说明
     */
    public static final String URI_TEMPLATE_PROMPT_DETAIL = "scribe://prompts/{promptCode}";

    /**
     * 动态资源模板 URI：按编码或短名读取单条制片技能标准 SKILL.md 正文
     */
    public static final String URI_TEMPLATE_SKILL_DETAIL = "scribe://skills/{skillCode}";

    /**
     * 动态资源模板 URI：读取指定作品的设定圣经与目录概览
     */
    public static final String URI_TEMPLATE_WORK_BIBLE = "scribe://works/{workId}/bible";

    /**
     * 匹配 {@code scribe://prompts/{promptCode}} 的正则
     */
    private static final Pattern PROMPT_DETAIL_URI_PATTERN = Pattern.compile("^scribe://prompts/([^/?#]+)$");

    /**
     * 匹配 {@code scribe://skills/{skillCode}} 的正则
     */
    private static final Pattern SKILL_DETAIL_URI_PATTERN = Pattern.compile("^scribe://skills/([^/?#]+)$");

    /**
     * 匹配 {@code scribe://works/{workId}/bible} 的正则
     */
    private static final Pattern WORK_BIBLE_URI_PATTERN = Pattern.compile("^scribe://works/(\\d+)/bible$");

    /**
     * 公共提示词模板服务（读取共享表 ai_prompt 与内置模板）
     */
    private final ScribePromptService promptService;

    /**
     * 作品服务
     */
    private final ScribeWorkService workService;

    /**
     * 分卷服务
     */
    private final ScribeVolumeService volumeService;

    /**
     * 章节服务
     */
    private final ScribeChapterService chapterService;

    /**
     * 设定库服务
     */
    private final ScribeLoreService loreService;

    /**
     * 视觉定妆、画风圣经与音色服务
     */
    private final ScribeCastingService castingService;

    /**
     * 站内 AI 生图服务（获取生图能力元数据）
     */
    private final ScribeImageService imageService;

    /**
     * 制片技能服务（读取共享表 ai_skill 与 5 套短剧制片内置规范）
     */
    private final ScribeSkillService skillService;

    /**
     * MCP 工具公共上下文（提供 JSON 序列化能力）
     */
    private final ScribeMcpToolContext toolContext;

    /**
     * 访问控制守卫
     */
    private final ScribeMcpAccessGuard accessGuard;

    /**
     * 构造 MCP Prompts 与 Resources 注册中心（Spring 自动装配入口）
     *
     * @param promptService  公共提示词模板服务
     * @param workService    作品服务
     * @param volumeService  分卷服务
     * @param chapterService 章节服务
     * @param loreService    设定库服务
     * @param castingService 视觉定妆服务
     * @param imageService   站内生图服务
     * @param skillService   制片技能服务
     * @param toolContext    MCP 公共上下文
     * @param accessGuard    访问控制守卫
     */
    @Autowired
    public ScribeMcpPromptResourceRegistry(ScribePromptService promptService,
                                           ScribeWorkService workService,
                                           ScribeVolumeService volumeService,
                                           ScribeChapterService chapterService,
                                           ScribeLoreService loreService,
                                           ScribeCastingService castingService,
                                           ScribeImageService imageService,
                                           ScribeSkillService skillService,
                                           ScribeMcpToolContext toolContext,
                                           ScribeMcpAccessGuard accessGuard) {
        this.promptService = promptService;
        this.workService = workService;
        this.volumeService = volumeService;
        this.chapterService = chapterService;
        this.loreService = loreService;
        this.castingService = castingService;
        this.imageService = imageService;
        this.skillService = skillService;
        this.toolContext = toolContext;
        this.accessGuard = accessGuard;
    }

    /**
     * 兼容构造器（供不注入技能服务的既有单元测试实例化）
     *
     * @param promptService  公共提示词模板服务
     * @param workService    作品服务
     * @param volumeService  分卷服务
     * @param chapterService 章节服务
     * @param loreService    设定库服务
     * @param castingService 视觉定妆服务
     * @param imageService   站内生图服务
     * @param toolContext    MCP 公共上下文
     * @param accessGuard    访问控制守卫
     */
    public ScribeMcpPromptResourceRegistry(ScribePromptService promptService,
                                           ScribeWorkService workService,
                                           ScribeVolumeService volumeService,
                                           ScribeChapterService chapterService,
                                           ScribeLoreService loreService,
                                           ScribeCastingService castingService,
                                           ScribeImageService imageService,
                                           ScribeMcpToolContext toolContext,
                                           ScribeMcpAccessGuard accessGuard) {
        this(promptService, workService, volumeService, chapterService, loreService,
                castingService, imageService, null, toolContext, accessGuard);
    }

    /**
     * 构建全部同步 MCP 原生 Prompt 规范（从共享表 {@code ai_prompt} 与内置模板加载）
     *
     * @return SDK Prompt 规范列表
     */
    public List<SyncPromptSpecification> promptSpecifications() {
        List<Map<String, Object>> templates = loadPromptTemplatesSafely();
        List<SyncPromptSpecification> specs = new ArrayList<>(templates.size());
        for (Map<String, Object> tpl : templates) {
            String code = stringOf(tpl.get("promptCode"));
            if (!StringUtils.hasText(code)) {
                continue;
            }
            String title = stringOf(tpl.get("name"));
            String desc = stringOf(tpl.get("remark"));
            if (!StringUtils.hasText(desc)) {
                desc = title;
            }
            List<McpSchema.PromptArgument> args = toPromptArguments(tpl.get("variables"));
            McpSchema.Prompt prompt = new McpSchema.Prompt(code, title, desc, args);
            specs.add(new SyncPromptSpecification(prompt, (transportContext, request) -> handleGetPrompt(code, request)));
        }
        log.info("写作台 MCP 原生 Prompt 注册完成, promptCount={}", specs.size());
        return List.copyOf(specs);
    }

    /**
     * 构建全部静态只读 MCP Resource 规范
     *
     * @return SDK 静态 Resource 规范列表
     */
    public List<SyncResourceSpecification> resourceSpecifications() {
        McpSchema.Resource capabilitiesRes = McpSchema.Resource.builder()
                .uri(URI_CAPABILITIES)
                .name("scribe-capabilities")
                .title("Nebula Scribe 平台能力与多模态审图规范")
                .description("返回站内 AI 生图能力、画幅映射、多模态缩略图审图参数（includePreview=true）及推荐主图选定闭环。")
                .mimeType("application/json")
                .build();

        McpSchema.Resource promptsRes = McpSchema.Resource.builder()
                .uri(URI_PROMPTS)
                .name("scribe-prompts")
                .title("写作台公共 AI 提示词目录（ai_prompt）")
                .description("实时读取共享表 ai_prompt 与内置模板中的全部 scribe.* 提示词清单与变量声明。")
                .mimeType("application/json")
                .build();

        List<SyncResourceSpecification> list = new ArrayList<>();
        list.add(new SyncResourceSpecification(capabilitiesRes, (ctx, req) -> readCapabilitiesResource(req.uri())));
        list.add(new SyncResourceSpecification(promptsRes, (ctx, req) -> readPromptsListResource(req.uri())));

        if (skillService != null) {
            McpSchema.Resource skillsRes = McpSchema.Resource.builder()
                    .uri(URI_SKILLS)
                    .name("scribe-skills")
                    .title("短剧制片规范技能目录（ai_skill）")
                    .description("实时读取与后台 Manager 共用的 ai_skill 表中已启用的短剧制片规范技能（含 G1~G4 质量闸门与绑定 MCP 工具）。")
                    .mimeType("application/json")
                    .build();
            list.add(new SyncResourceSpecification(skillsRes, (ctx, req) -> readSkillsListResource(req.uri())));
        }
        return List.copyOf(list);
    }

    /**
     * 构建全部动态只读 MCP ResourceTemplate 规范
     *
     * @return SDK ResourceTemplate 规范列表
     */
    public List<SyncResourceTemplateSpecification> resourceTemplateSpecifications() {
        McpSchema.ResourceTemplate promptDetailTpl = McpSchema.ResourceTemplate.builder()
                .uriTemplate(URI_TEMPLATE_PROMPT_DETAIL)
                .name("scribe-prompt-detail")
                .title("读取单条 ai_prompt 模板正文（Markdown）")
                .description("按 promptCode 实时读取共享表 ai_prompt 或内置模板的完整正文与变量表，例如 scribe://prompts/scribe.image.casting.character。")
                .mimeType("text/markdown")
                .build();

        McpSchema.ResourceTemplate workBibleTpl = McpSchema.ResourceTemplate.builder()
                .uriTemplate(URI_TEMPLATE_WORK_BIBLE)
                .name("scribe-work-bible")
                .title("读取作品设定圣经与目录概览（只读 JSON）")
                .description("按 workId 只读拉取当前作者作品元信息、分卷章节目录、画风圣经、固定设定与角色音色，例如 scribe://works/6/bible。")
                .mimeType("application/json")
                .build();

        List<SyncResourceTemplateSpecification> list = new ArrayList<>();
        list.add(new SyncResourceTemplateSpecification(promptDetailTpl, (ctx, req) -> readPromptDetailResource(req.uri())));
        list.add(new SyncResourceTemplateSpecification(workBibleTpl, (ctx, req) -> readWorkBibleResource(req.uri())));

        if (skillService != null) {
            McpSchema.ResourceTemplate skillDetailTpl = McpSchema.ResourceTemplate.builder()
                    .uriTemplate(URI_TEMPLATE_SKILL_DETAIL)
                    .name("scribe-skill-detail")
                    .title("读取单条制片技能标准 SKILL.md 正文")
                    .description("按 skillCode 或短名实时读取共享表 ai_skill 中的制片规范全文，例如 scribe://skills/SCRIBE_DRAMA_PIPELINE 或 scribe://skills/scribe-i2v-motion-director。")
                    .mimeType("text/markdown")
                    .build();
            list.add(new SyncResourceTemplateSpecification(skillDetailTpl, (ctx, req) -> readSkillDetailResource(req.uri())));
        }
        return List.copyOf(list);
    }

    /**
     * 为前台 {@code /scribe/mcp/catalog} 目录接口构建实时 Prompt 清单
     *
     * @return Prompt 元信息列表
     */
    @SuppressWarnings("unchecked")
    public List<ScribeMcpCatalogVO.PromptMetaItem> buildPromptCatalogItems() {
        List<Map<String, Object>> templates = loadPromptTemplatesSafely();
        List<ScribeMcpCatalogVO.PromptMetaItem> items = new ArrayList<>(templates.size());
        for (Map<String, Object> tpl : templates) {
            ScribeMcpCatalogVO.PromptMetaItem item = new ScribeMcpCatalogVO.PromptMetaItem();
            item.setName(stringOf(tpl.get("promptCode")));
            item.setTitle(stringOf(tpl.get("name")));
            item.setDescription(StringUtils.hasText(stringOf(tpl.get("remark")))
                    ? stringOf(tpl.get("remark"))
                    : stringOf(tpl.get("name")));
            item.setSource(stringOf(tpl.get("source")));
            Object vars = tpl.get("variables");
            if (vars instanceof List<?> list) {
                List<Map<String, Object>> typed = new ArrayList<>(list.size());
                for (Object elem : list) {
                    if (elem instanceof Map<?, ?> m) {
                        typed.add((Map<String, Object>) m);
                    }
                }
                item.setArguments(typed);
            } else {
                item.setArguments(Collections.emptyList());
            }
            items.add(item);
        }
        return items;
    }

    /**
     * 为前台 {@code /scribe/mcp/catalog} 目录接口构建只读 Resource 与模板清单
     *
     * @return Resource 元信息列表
     */
    public List<ScribeMcpCatalogVO.ResourceMetaItem> buildResourceCatalogItems() {
        List<ScribeMcpCatalogVO.ResourceMetaItem> items = new ArrayList<>(4);
        items.add(resourceMeta(
                URI_CAPABILITIES,
                "scribe-capabilities",
                "平台能力与多模态审图规范",
                "返回站内 AI 生图状态、画幅映射、includePreview=true 审图缩略图参数与主图切换闭环。",
                "application/json",
                false));
        items.add(resourceMeta(
                URI_PROMPTS,
                "scribe-prompts",
                "写作台公共提示词目录（ai_prompt）",
                "实时返回平台共享表 ai_prompt 与内置的 scribe.* 提示词清单与变量声明。",
                "application/json",
                false));
        items.add(resourceMeta(
                URI_TEMPLATE_PROMPT_DETAIL,
                "scribe-prompt-detail",
                "单条提示词模板正文（Markdown）",
                "按 promptCode 读取单条 ai_prompt 模板的完整正文与参数说明。",
                "text/markdown",
                true));
        items.add(resourceMeta(
                URI_TEMPLATE_WORK_BIBLE,
                "scribe-work-bible",
                "作品设定圣经与目录概览（只读 JSON）",
                "按 workId 读取当前作者名下作品元信息、目录、画风圣经、固定设定与角色音色。",
                "application/json",
                true));
        if (skillService != null) {
            items.add(resourceMeta(
                    URI_SKILLS,
                    "scribe-skills",
                    "短剧制片规范技能目录（ai_skill）",
                    "实时返回与后台 Manager 共用的 ai_skill 中已启用的短剧制片规范技能列表。",
                    "application/json",
                    false));
            items.add(resourceMeta(
                    URI_TEMPLATE_SKILL_DETAIL,
                    "scribe-skill-detail",
                    "单条制片技能标准 SKILL.md 正文",
                    "按 skillCode 或短名实时读取制片规范全文（如 scribe://skills/scribe-i2v-motion-director）。",
                    "text/markdown",
                    true));
        }
        return items;
    }

    /**
     * 处理 {@code prompts/get} 请求：实时从 {@link ScribePromptService} 加载并渲染变量
     *
     * @param promptCode 提示词编码
     * @param request    MCP 获取提示词请求
     * @return 渲染后的提示词消息结果
     */
    private McpSchema.GetPromptResult handleGetPrompt(String promptCode, McpSchema.GetPromptRequest request) {
        ensureReadAccess("prompt:" + promptCode);
        Map<String, Object> arguments = request != null && request.arguments() != null
                ? request.arguments()
                : Collections.emptyMap();
        Map<String, Object> view = promptService.getAndRender(promptCode, arguments);
        String rendered = stringOf(view.get("renderedContent"));
        String text = StringUtils.hasText(rendered) ? rendered : stringOf(view.get("content"));
        String remark = stringOf(view.get("remark"));
        String description = StringUtils.hasText(remark) ? remark : stringOf(view.get("name"));
        McpSchema.Role role = "assistant".equalsIgnoreCase(stringOf(view.get("role")))
                ? McpSchema.Role.ASSISTANT
                : McpSchema.Role.USER;
        log.info("MCP prompts/get 渲染完成, promptCode={}, argCount={}", promptCode, arguments.size());
        return new McpSchema.GetPromptResult(
                description,
                List.of(new McpSchema.PromptMessage(role, new McpSchema.TextContent(text))));
    }

    /**
     * 读取静态只读资源 {@code scribe://capabilities}
     *
     * @param uri 请求 URI
     * @return JSON 资源内容
     */
    private McpSchema.ReadResourceResult readCapabilitiesResource(String uri) {
        ensureReadAccess("resource:" + URI_CAPABILITIES);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("serverName", ScribeMcpConfig.SERVER_NAME);
        payload.put("serverVersion", ScribeMcpConfig.SERVER_VERSION);
        payload.put("endpointPath", ScribeMcpConfig.ENDPOINT_PATH);
        payload.put("imageGeneration", imageService != null ? imageService.status() : Map.of("enabled", false));
        payload.put("multimodalPreview", Map.of(
                "enabled", true,
                "supportedTools", List.of("get_drama_context", "list_casting_groups"),
                "defaultMaxEdge", ScribeMcpImagePreviewService.DEFAULT_MAX_EDGE,
                "maxImagesPerCall", 12,
                "closedLoopTools", List.of("save_shot_media", "save_casting"),
                "workflow", "传 includePreview=true 查看压缩缩略图 -> 亲眼评估画质/一致性/手部细节 -> 直接调 save_shot_media(action='select_take') 或 save_casting(action='set_primary_image') 选定主图"
        ));
        payload.put("nativePrompts", buildPromptCatalogItems().stream()
                .map(ScribeMcpCatalogVO.PromptMetaItem::getName)
                .toList());
        payload.put("resourceTemplates", List.of(URI_TEMPLATE_PROMPT_DETAIL, URI_TEMPLATE_WORK_BIBLE));
        return jsonResource(uri, payload);
    }

    /**
     * 读取静态只读资源 {@code scribe://prompts}
     *
     * @param uri 请求 URI
     * @return JSON 资源内容
     */
    private McpSchema.ReadResourceResult readPromptsListResource(String uri) {
        ensureReadAccess("resource:" + URI_PROMPTS);
        List<Map<String, Object>> templates = loadPromptTemplatesSafely();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("count", templates.size());
        payload.put("prompts", templates);
        return jsonResource(uri, payload);
    }

    /**
     * 读取动态只读资源 {@code scribe://prompts/{promptCode}}
     *
     * @param uri 请求 URI
     * @return Markdown 格式的模板详情
     */
    private McpSchema.ReadResourceResult readPromptDetailResource(String uri) {
        ensureReadAccess("resource:" + URI_TEMPLATE_PROMPT_DETAIL);
        Matcher matcher = PROMPT_DETAIL_URI_PATTERN.matcher(uri != null ? uri.trim() : "");
        if (!matcher.matches()) {
            throw new IllegalArgumentException("无效的提示词资源 URI，预期格式 scribe://prompts/{promptCode}");
        }
        String promptCode = URLDecoder.decode(matcher.group(1), StandardCharsets.UTF_8);
        Map<String, Object> tpl = promptService.getAndRender(promptCode, null);

        StringBuilder md = new StringBuilder();
        md.append("# ").append(stringOf(tpl.get("name"))).append("\n\n");
        md.append("- **promptCode**: `").append(stringOf(tpl.get("promptCode"))).append("`\n");
        md.append("- **role**: `").append(stringOf(tpl.get("role"))).append("`\n");
        md.append("- **source**: `").append(stringOf(tpl.get("source"))).append("`\n");
        if (StringUtils.hasText(stringOf(tpl.get("remark")))) {
            md.append("- **remark**: ").append(stringOf(tpl.get("remark"))).append("\n");
        }
        List<McpSchema.PromptArgument> args = toPromptArguments(tpl.get("variables"));
        if (!args.isEmpty()) {
            md.append("\n## Variables\n\n");
            for (McpSchema.PromptArgument arg : args) {
                md.append("- `").append(arg.name()).append("`")
                        .append(Boolean.TRUE.equals(arg.required()) ? " (required)" : " (optional)")
                        .append(": ").append(arg.description() != null ? arg.description() : "")
                        .append("\n");
            }
        }
        md.append("\n## Template Content\n\n```text\n")
                .append(stringOf(tpl.get("content")).trim())
                .append("\n```\n");

        log.info("MCP resources/read 提示词详情完成, uri={}, promptCode={}", uri, promptCode);
        return new McpSchema.ReadResourceResult(List.of(
                new McpSchema.TextResourceContents(uri, "text/markdown", md.toString())));
    }

    /**
     * 读取动态只读资源 {@code scribe://works/{workId}/bible}
     *
     * @param uri 请求 URI
     * @return JSON 格式的作品设定圣经
     */
    private McpSchema.ReadResourceResult readWorkBibleResource(String uri) {
        ensureReadAccess("resource:" + URI_TEMPLATE_WORK_BIBLE);
        Matcher matcher = WORK_BIBLE_URI_PATTERN.matcher(uri != null ? uri.trim() : "");
        if (!matcher.matches()) {
            throw new IllegalArgumentException("无效的作品圣经资源 URI，预期格式 scribe://works/{workId}/bible（workId 为数字）");
        }
        Long workId = Long.parseLong(matcher.group(1));
        WorkDetailVO work = workService.detail(workId);
        List<LoreEntryVO> pinnedDetails = loreService.list(workId, null).stream()
                .filter(entry -> Boolean.TRUE.equals(entry.getPinned()))
                .map(entry -> loreService.detail(workId, entry.getId()))
                .toList();

        Map<String, Object> bible = new LinkedHashMap<>();
        bible.put("work", work);
        bible.put("volumes", volumeService.list(workId));
        bible.put("chapters", chapterService.list(workId));
        bible.put("styleBible", castingService.getStyleBible(workId));
        bible.put("pinnedLore", pinnedDetails);
        bible.put("characterVoices", castingService.listVoices(workId));

        log.info("MCP resources/read 作品圣经完成, uri={}, workId={}", uri, workId);
        return jsonResource(uri, bible);
    }

    /**
     * 读取静态只读资源 {@code scribe://skills}
     *
     * @param uri 请求 URI
     * @return JSON 格式的制片技能目录
     */
    private McpSchema.ReadResourceResult readSkillsListResource(String uri) {
        ensureReadAccess("resource:" + URI_SKILLS);
        List<ScribeSkillVO> skills = skillService.listEnabledScribeSkills();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("count", skills.size());
        payload.put("skills", skills);
        return jsonResource(uri, payload);
    }

    /**
     * 读取动态只读资源 {@code scribe://skills/{skillCode}}
     *
     * @param uri 请求 URI
     * @return Markdown 格式的标准 SKILL.md 正文
     */
    private McpSchema.ReadResourceResult readSkillDetailResource(String uri) {
        ensureReadAccess("resource:" + URI_TEMPLATE_SKILL_DETAIL);
        Matcher matcher = SKILL_DETAIL_URI_PATTERN.matcher(uri != null ? uri.trim() : "");
        if (!matcher.matches()) {
            throw new IllegalArgumentException("无效的技能资源 URI，预期格式 scribe://skills/{skillCode}");
        }
        String skillCode = URLDecoder.decode(matcher.group(1), StandardCharsets.UTF_8);
        String md = skillService.exportSkillMd(skillCode);
        log.info("MCP resources/read 制片技能全文完成, uri={}, skillCode={}", uri, skillCode);
        return new McpSchema.ReadResourceResult(List.of(
                new McpSchema.TextResourceContents(uri, "text/markdown", md)));
    }

    /**
     * 统一校验只读 Scope 授权
     *
     * @param target 资源或 Prompt 标识
     */
    private void ensureReadAccess(String target) {
        if (!accessGuard.isGranted(target, ScribeMcpScopes.READ)) {
            throw new IllegalArgumentException("当前凭证缺少授权范围 " + ScribeMcpScopes.READ + "，无权读取 " + target);
        }
    }

    /**
     * 构造 JSON 文本形式的 MCP 资源读取结果
     *
     * @param uri     资源 URI
     * @param payload 待序列化对象
     * @return MCP 读取结果
     */
    private McpSchema.ReadResourceResult jsonResource(String uri, Object payload) {
        return new McpSchema.ReadResourceResult(List.of(
                new McpSchema.TextResourceContents(uri, "application/json", toolContext.toJson(payload))));
    }

    /**
     * 安全拉取写作台提示词模板列表（防止初始化阶段异常阻断 MCP 服务启动）
     *
     * @return 模板视图列表
     */
    private List<Map<String, Object>> loadPromptTemplatesSafely() {
        try {
            List<Map<String, Object>> list = promptService.listTemplates("scribe.", null);
            return list != null ? list : Collections.emptyList();
        } catch (Exception e) {
            log.warn("加载写作台 ai_prompt 模板失败，已降级为空列表, reason={}", e.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * 将 {@code ai_prompt.variables} 变量声明列表转为 MCP {@link McpSchema.PromptArgument} 列表
     *
     * @param rawVariables 原始变量对象
     * @return MCP 参数声明列表
     */
    private static List<McpSchema.PromptArgument> toPromptArguments(Object rawVariables) {
        if (!(rawVariables instanceof List<?> list) || list.isEmpty()) {
            return Collections.emptyList();
        }
        List<McpSchema.PromptArgument> args = new ArrayList<>(list.size());
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> map)) {
                continue;
            }
            String name = stringOf(map.get("name"));
            if (!StringUtils.hasText(name)) {
                continue;
            }
            String desc = stringOf(map.get("description"));
            boolean required = Boolean.TRUE.equals(map.get("required"))
                    || "true".equalsIgnoreCase(stringOf(map.get("required")));
            args.add(new McpSchema.PromptArgument(name, name, desc, required));
        }
        return args;
    }

    /**
     * 构造目录用 Resource 元信息条目
     *
     * @param uri         资源 URI 或模板
     * @param name        唯一名称
     * @param title       中文标题
     * @param description 描述
     * @param mimeType    MIME 类型
     * @param template    是否为动态模板
     * @return 目录条目
     */
    private static ScribeMcpCatalogVO.ResourceMetaItem resourceMeta(String uri,
                                                                    String name,
                                                                    String title,
                                                                    String description,
                                                                    String mimeType,
                                                                    boolean template) {
        ScribeMcpCatalogVO.ResourceMetaItem item = new ScribeMcpCatalogVO.ResourceMetaItem();
        item.setUri(uri);
        item.setName(name);
        item.setTitle(title);
        item.setDescription(description);
        item.setMimeType(mimeType);
        item.setTemplate(template);
        return item;
    }

    /**
     * 空值安全字符串提取
     *
     * @param value 目标对象
     * @return 字符串或空串
     */
    private static String stringOf(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
