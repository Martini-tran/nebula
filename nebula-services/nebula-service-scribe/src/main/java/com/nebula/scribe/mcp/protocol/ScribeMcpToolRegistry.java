package com.nebula.scribe.mcp.protocol;

import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.mcp.spi.ScribeMcpAccessGuard;
import com.nebula.scribe.mcp.spi.ScribeMcpProfile;
import com.nebula.scribe.mcp.spi.ScribeMcpRichToolResult;
import com.nebula.scribe.mcp.spi.ScribeMcpToolContext;
import com.nebula.scribe.mcp.spi.ScribeMcpToolKind;
import com.nebula.scribe.mcp.spi.ScribeMcpToolProvider;
import com.nebula.scribe.mcp.spi.ScribeMcpToolSpec;
import com.nebula.scribe.mcp.vo.ScribeMcpCatalogVO;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 写作台 MCP 工具注册中心
 * 1. 自动发现并按优先级装配全部 {@link ScribeMcpToolProvider} 扩展提供者，校验工具名全局唯一
 * 2. 统一封装权限守卫、MCP ToolAnnotations 与业务异常转 {@code isError} 响应，同时生成前台目录视图
 *
 * @date: 2026-12-26 17:48:00
 * @author xiangqian
 */
@Slf4j
@Component
public class ScribeMcpToolRegistry {

    /**
     * 排序后的全部工具扩展提供者
     */
    private final List<ScribeMcpToolProvider> providers;

    /**
     * 工具公共执行上下文
     */
    private final ScribeMcpToolContext toolContext;

    /**
     * 访问控制守卫接口
     */
    private final ScribeMcpAccessGuard accessGuard;

    /**
     * 缓存装配完成的分组目录结构
     */
    private final List<RegisteredGroup> registeredGroups;

    /**
     * 可选 MCP 调用观测统计器（非必须，单测不注入时自动跳过）
     */
    @Autowired(required = false)
    private ScribeMcpTelemetry telemetry;

    /**
     * 构造注册中心并收集全部工具提供者
     *
     * @param providers   Spring 容器中全部 {@link ScribeMcpToolProvider} 实现
     * @param toolContext 工具公共上下文
     * @param accessGuard 访问控制守卫
     */
    public ScribeMcpToolRegistry(List<ScribeMcpToolProvider> providers,
                                 ScribeMcpToolContext toolContext,
                                 ScribeMcpAccessGuard accessGuard) {
        this.providers = providers.stream()
                .sorted(Comparator.comparingInt(ScribeMcpToolProvider::order))
                .toList();
        this.toolContext = toolContext;
        this.accessGuard = accessGuard;
        this.registeredGroups = collectGroups();
    }

    /**
     * 生成供 MCP Java SDK 注册的全量同步工具规范列表
     *
     * @return SDK 工具规范列表
     */
    public List<SyncToolSpecification> specifications() {
        return specifications(ScribeMcpProfile.FULL);
    }

    /**
     * 按场景 Profile 裁剪生成同步工具规范列表
     *
     * @param profile 场景工具集配置
     * @return 对应场景的工具规范列表
     */
    public List<SyncToolSpecification> specifications(ScribeMcpProfile profile) {
        ScribeMcpProfile target = profile != null ? profile : ScribeMcpProfile.FULL;
        List<SyncToolSpecification> specs = new ArrayList<>();
        for (RegisteredGroup group : registeredGroups) {
            if (!target.includesGroup(group.provider().groupId())) {
                continue;
            }
            for (ScribeMcpToolSpec spec : group.specs()) {
                specs.add(toSdkSpec(spec));
            }
        }
        return specs;
    }

    /**
     * 生成供前台 MCP 文档页渲染的全量实时目录视图
     *
     * @param serverName    服务端名称
     * @param serverVersion 服务端版本
     * @param endpointPath  MCP 相对路径
     * @param instructions  全局说明
     * @return 目录响应视图
     */
    public ScribeMcpCatalogVO buildCatalog(String serverName,
                                           String serverVersion,
                                           String endpointPath,
                                           String instructions) {
        return buildCatalog(serverName, serverVersion, endpointPath, instructions, ScribeMcpProfile.FULL);
    }

    /**
     * 按场景 Profile 生成实时目录视图
     *
     * @param serverName    服务端名称
     * @param serverVersion 服务端版本
     * @param endpointPath  MCP 相对路径
     * @param instructions  全局说明
     * @param profile       场景工具集配置
     * @return 目录响应视图
     */
    public ScribeMcpCatalogVO buildCatalog(String serverName,
                                           String serverVersion,
                                           String endpointPath,
                                           String instructions,
                                           ScribeMcpProfile profile) {
        ScribeMcpProfile target = profile != null ? profile : ScribeMcpProfile.FULL;
        ScribeMcpCatalogVO vo = new ScribeMcpCatalogVO();
        vo.setServerName(serverName);
        vo.setServerVersion(serverVersion);
        vo.setProfile(target.getCode());
        vo.setEndpointPath(target == ScribeMcpProfile.FULL
                ? endpointPath
                : endpointPath + "?profile=" + target.getCode());
        vo.setTransport("Streamable HTTP（无状态 POST JSON-RPC 2.0）");
        vo.setScopeEnforced(accessGuard.isScopeEnforced());
        vo.setAuthSummary(accessGuard.isScopeEnforced()
                ? "已启用细粒度 Scope 权限控制：API Key 需具备对应工具声明的 Scope，登录态按当前作者数据隔离。"
                : "当前暂不区分细粒度权限：凭有效 API Key（apikey 请求头）或登录态即可调用全部工具，数据按作者账号严格隔离；各工具已预留 Scope 标识以便后续扩展。");
        vo.setInstructions(instructions);

        List<ScribeMcpCatalogVO.ToolGroupItem> groupItems = new ArrayList<>(registeredGroups.size());
        int total = 0;
        for (RegisteredGroup group : registeredGroups) {
            if (!target.includesGroup(group.provider().groupId())) {
                continue;
            }
            ScribeMcpCatalogVO.ToolGroupItem g = new ScribeMcpCatalogVO.ToolGroupItem();
            g.setGroupId(group.provider().groupId());
            g.setGroupName(group.provider().groupName());
            g.setDescription(group.provider().groupDescription());

            List<ScribeMcpCatalogVO.ToolMetaItem> toolItems = new ArrayList<>(group.specs().size());
            for (ScribeMcpToolSpec spec : group.specs()) {
                ScribeMcpCatalogVO.ToolMetaItem item = new ScribeMcpCatalogVO.ToolMetaItem();
                item.setName(spec.name());
                item.setTitle(spec.title());
                item.setKind(spec.kind().getCode());
                item.setKindLabel(spec.kind().getLabel());
                item.setPlannedScope(spec.plannedScope());
                item.setDescription(spec.description());
                item.setSafetyNote(spec.safetyNote());
                item.setDestructiveHint(spec.destructiveHint());
                item.setOpenWorldHint(spec.openWorldHint());
                item.setInputSchema(spec.inputSchema());
                toolItems.add(item);
                total++;
            }
            g.setTools(toolItems);
            groupItems.add(g);
        }

        vo.setTotalTools(total);
        vo.setGroups(groupItems);
        return vo;
    }

    /**
     * 遍历提供者收集工具并检查工具名称全局唯一性
     *
     * @return 注册完成的分组列表
     */
    private List<RegisteredGroup> collectGroups() {
        List<RegisteredGroup> groups = new ArrayList<>(providers.size());
        Set<String> seenNames = new HashSet<>();
        for (ScribeMcpToolProvider provider : providers) {
            List<ScribeMcpToolSpec> specs = provider.provide(toolContext);
            for (ScribeMcpToolSpec spec : specs) {
                if (!seenNames.add(spec.name())) {
                    throw new IllegalStateException("检测到重复注册的写作台 MCP 工具名: " + spec.name());
                }
            }
            groups.add(new RegisteredGroup(provider, List.copyOf(specs)));
        }
        log.info("写作台 MCP 工具注册中心初始化完成, providerCount={}, toolCount={}, scopeEnforced={}",
                groups.size(), seenNames.size(), accessGuard.isScopeEnforced());
        return List.copyOf(groups);
    }

    /**
     * 将自定义工具规范转换为 MCP Java SDK 的同步工具定义
     *
     * @param spec 工具规范
     * @return SDK 同步工具规范
     */
    private SyncToolSpecification toSdkSpec(ScribeMcpToolSpec spec) {
        McpSchema.ToolAnnotations annotations = new McpSchema.ToolAnnotations(
                spec.title(),
                spec.kind() == ScribeMcpToolKind.READ,
                spec.destructiveHint(),
                spec.idempotentHint(),
                spec.openWorldHint(),
                false);

        McpSchema.JsonSchema schema = toolContext.convert(spec.inputSchema(), McpSchema.JsonSchema.class);
        McpSchema.Tool tool = McpSchema.Tool.builder()
                .name(spec.name())
                .title(spec.title())
                .description(spec.description())
                .inputSchema(schema)
                .annotations(annotations)
                .build();

        return SyncToolSpecification.builder()
                .tool(tool)
                .callHandler((transportContext, request) -> invoke(spec, request))
                .build();
    }

    /**
     * 执行单次工具调用，将鉴权拦截、参数错误与业务异常统一转为模型可读的 {@code isError} 结果
     *
     * @param spec    目标工具规范
     * @param request MCP 工具调用请求
     * @return 工具调用结果
     */
    private CallToolResult invoke(ScribeMcpToolSpec spec, McpSchema.CallToolRequest request) {
        long startNs = System.nanoTime();
        if (!accessGuard.isGranted(spec.name(), spec.plannedScope())) {
            String msg = "当前凭证缺少授权范围 " + spec.plannedScope() + "，无权调用工具 " + spec.name();
            recordTelemetry(spec.name(), false, startNs, msg.length(), msg);
            return errorResult(msg);
        }
        try {
            Object data = spec.handler().apply(new com.nebula.scribe.mcp.spi.ScribeMcpToolArgs(request.arguments()));
            if (data instanceof ScribeMcpRichToolResult rich) {
                String json = toolContext.toJson(rich.data());
                CallToolResult.Builder builder = CallToolResult.builder()
                        .addTextContent(json)
                        .isError(false);
                if (rich.images() != null) {
                    for (ScribeMcpRichToolResult.PreviewImage img : rich.images()) {
                        if (img == null || img.base64Data() == null || img.base64Data().isBlank()) {
                            continue;
                        }
                        if (img.caption() != null && !img.caption().isBlank()) {
                            builder.addTextContent(img.caption());
                        }
                        builder.addContent(new McpSchema.ImageContent(
                                null,
                                img.base64Data(),
                                img.mimeType() != null ? img.mimeType() : "image/jpeg"));
                    }
                }
                recordTelemetry(spec.name(), true, startNs, json.length(), null);
                return builder.build();
            }
            String json = toolContext.toJson(data);
            recordTelemetry(spec.name(), true, startNs, json.length(), null);
            return CallToolResult.builder()
                    .addTextContent(json)
                    .isError(false)
                    .build();
        } catch (BizException e) {
            log.warn("写作台 MCP 工具业务校验未通过, tool={}, code={}, msg={}", spec.name(), e.getCode(), e.getMessage());
            recordTelemetry(spec.name(), false, startNs, safeLen(e.getMessage()), e.getMessage());
            return errorResult(e.getMessage());
        } catch (IllegalArgumentException e) {
            log.warn("写作台 MCP 工具参数不合法, tool={}, msg={}", spec.name(), e.getMessage());
            recordTelemetry(spec.name(), false, startNs, safeLen(e.getMessage()), e.getMessage());
            return errorResult(e.getMessage());
        } catch (Exception e) {
            log.error("写作台 MCP 工具执行异常, tool={}", spec.name(), e);
            recordTelemetry(spec.name(), false, startNs, 12, e.getClass().getSimpleName());
            return errorResult("服务处理失败，请稍后重试");
        }
    }

    /**
     * 注入观测统计器（便于单测手动装配）
     */
    public void setTelemetry(ScribeMcpTelemetry telemetry) {
        this.telemetry = telemetry;
    }

    private void recordTelemetry(String toolName, boolean success, long startNs, int responseChars, String error) {
        if (telemetry != null) {
            long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
            telemetry.record(UserContext.getUserId(), toolName, success, elapsedMs, responseChars, error);
        }
    }

    private static int safeLen(String s) {
        return s == null ? 0 : s.length();
    }

    /**
     * 构造工具错误返回对象
     *
     * @param message 错误说明
     * @return 带 {@code isError=true} 的调用结果
     */
    private static CallToolResult errorResult(String message) {
        return CallToolResult.builder()
                .addTextContent(message != null ? message : "调用失败")
                .isError(true)
                .build();
    }

    /**
     * 已注册的工具分组内部记录
     *
     * @param provider 扩展提供者实例
     * @param specs    提供者产出的工具规范列表
     * @date: 2026-12-26 17:48:00
     * @author xiangqian
     */
    private record RegisteredGroup(
            /**
             * 工具提供者实例
             */
            ScribeMcpToolProvider provider,
            /**
             * 工具规范只读列表
             */
            List<ScribeMcpToolSpec> specs
    ) {
    }
}
