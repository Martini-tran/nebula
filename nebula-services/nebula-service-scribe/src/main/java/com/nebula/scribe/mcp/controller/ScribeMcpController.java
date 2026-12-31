package com.nebula.scribe.mcp.controller;

import cn.dev33.satoken.apikey.annotation.SaCheckApiKey;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.domain.R;
import com.nebula.scribe.mcp.protocol.ScribeMcpConfig;
import com.nebula.scribe.mcp.protocol.ScribeMcpDocsRenderer;
import com.nebula.scribe.mcp.protocol.ScribeMcpPromptResourceRegistry;
import com.nebula.scribe.mcp.protocol.ScribeMcpServerRouter;
import com.nebula.scribe.mcp.protocol.ScribeMcpTelemetry;
import com.nebula.scribe.mcp.protocol.ScribeMcpToolRegistry;
import com.nebula.scribe.mcp.spi.ScribeMcpProfile;
import com.nebula.scribe.mcp.vo.ScribeMcpCatalogVO;
import com.nebula.scribe.service.ScribeWorkGuard;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 写作台 MCP 端点与能力目录控制器
 * 1. {@code POST /scribe/mcp} 承接 Streamable HTTP 无状态 JSON-RPC 2.0 报文，支持 {@code ?profile=full|writing|drama} 按场景裁剪工具集
 * 2. {@code DELETE /scribe/mcp} 按 Streamable HTTP 规范返回 204，{@code GET /scribe/mcp/catalog|mcp.md|llms.txt} 实时输出单一事实来源文档
 *
 * @date: 2026-12-26 17:48:00
 * @author xiangqian
 */
@RestController
@RequestMapping("/mcp")
@RequiredArgsConstructor
public class ScribeMcpController {

    /**
     * 多场景 MCP Profile 路由器
     */
    private final ScribeMcpServerRouter serverRouter;

    /**
     * MCP 工具注册中心
     */
    private final ScribeMcpToolRegistry registry;

    /**
     * MCP 原生 Prompts 与只读 Resources 注册中心
     */
    private final ScribeMcpPromptResourceRegistry promptResourceRegistry;

    /**
     * MCP 公开 Markdown / llms.txt 实时渲染器
     */
    private final ScribeMcpDocsRenderer docsRenderer;

    /**
     * 作者归属与管理员权限守卫（用于隔离观测指标查询）
     */
    private final ScribeWorkGuard workGuard;

    /**
     * MCP 调用观测与 Token 统计组件
     */
    @Autowired(required = false)
    private ScribeMcpTelemetry telemetry;

    /**
     * 处理 MCP 客户端 JSON-RPC 请求与通知（支持可选 {@code ?profile=writing|drama|full} 裁剪工具集）
     *
     * @param profile 可选场景模式（writing 仅小说创作 / drama 仅短剧制片 / full 全量）
     * @param body    原始 JSON-RPC 请求体
     * @return JSON-RPC 响应或 202 Accepted
     */
    @PostMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @SaCheckApiKey
    public ResponseEntity<String> message(@RequestParam(required = false) String profile,
                                          @RequestBody(required = false) String body) {
        return serverRouter.dispatch(profile, body);
    }

    /**
     * MCP 服务端推送流占位：无状态模式下按规范返回 405 Method Not Allowed
     *
     * @return 405 响应（含 Allow: POST, DELETE）
     */
    @GetMapping
    @SaCheckApiKey
    public ResponseEntity<Void> stream() {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .allow(HttpMethod.POST, HttpMethod.DELETE)
                .build();
    }

    /**
     * MCP 会话终止端点：无状态模式下按 Streamable HTTP 规范返回 204 No Content
     *
     * @return 204 空响应
     */
    @DeleteMapping
    @SaCheckApiKey
    public ResponseEntity<Void> closeSession() {
        return ResponseEntity.noContent().build();
    }

    /**
     * 获取写作台 MCP 实时能力目录与接入说明（支持按 {@code ?profile=} 预览裁剪后的工具列表）
     *
     * @param profile 可选场景模式
     * @return MCP 目录响应视图
     */
    @GetMapping("/catalog")
    public R<ScribeMcpCatalogVO> catalog(@RequestParam(required = false) String profile) {
        return R.success(buildFullCatalog(ScribeMcpProfile.resolve(profile)));
    }

    /**
     * 动态渲染公开的 {@code mcp.md} 接入规范（免鉴权，支持 {@code ?profile=}）
     *
     * @param profile 可选场景模式
     * @param request HTTP 请求（用于解析当前对外访问域名）
     * @return UTF-8 Markdown 文档
     */
    @GetMapping(value = "/mcp.md", produces = "text/markdown;charset=UTF-8")
    public ResponseEntity<String> mcpMarkdown(@RequestParam(required = false) String profile,
                                              HttpServletRequest request) {
        ScribeMcpProfile resolved = ScribeMcpProfile.resolve(profile);
        String markdown = docsRenderer.renderMcpMd(buildFullCatalog(resolved), resolveBaseUrl(request));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(markdown);
    }

    /**
     * 动态渲染公开的 {@code llms.txt} 导航文档（免鉴权，内容与注册中心实时同步）
     *
     * @param profile 可选场景模式
     * @param request HTTP 请求（用于解析当前对外访问域名）
     * @return UTF-8 纯文本文档
     */
    @GetMapping(value = "/llms.txt", produces = "text/plain;charset=UTF-8")
    public ResponseEntity<String> llmsTxt(@RequestParam(required = false) String profile,
                                          HttpServletRequest request) {
        ScribeMcpProfile resolved = ScribeMcpProfile.resolve(profile);
        String text = docsRenderer.renderLlmsTxt(buildFullCatalog(resolved), resolveBaseUrl(request));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(text);
    }

    /**
     * 查询写作台 MCP 工具调用观测指标与最近轨迹（严格按权限隔离：普通作者仅看本人统计，管理员可看全站汇总）
     *
     * @param recentLimit 返回最近轨迹条数，默认 20
     * @param mineOnly    管理员可选参数：true 时仅查看管理员本人轨迹
     * @return 指标快照
     */
    @GetMapping("/metrics")
    @SaCheckApiKey
    public R<Map<String, Object>> metrics(@RequestParam(defaultValue = "20") int recentLimit,
                                          @RequestParam(defaultValue = "false") boolean mineOnly) {
        if (telemetry == null) {
            return R.success(Map.of("totalCalls", 0, "totalErrors", 0, "totalEstimatedTokens", 0));
        }
        Long userId = UserContext.getUserId();
        boolean admin = workGuard.isAdmin(userId);
        if (admin && !mineOnly) {
            return R.success(telemetry.snapshot(recentLimit));
        }
        return R.success(telemetry.snapshotForUser(userId, recentLimit));
    }

    /**
     * 汇总指定 Profile 的全量工具、原生 Prompts 与只读 Resources 目录
     *
     * @param profile 场景配置
     * @return 完整目录视图
     */
    private ScribeMcpCatalogVO buildFullCatalog(ScribeMcpProfile profile) {
        ScribeMcpCatalogVO catalog = registry.buildCatalog(
                ScribeMcpConfig.SERVER_NAME,
                ScribeMcpConfig.SERVER_VERSION,
                ScribeMcpConfig.ENDPOINT_PATH,
                ScribeMcpConfig.instructionsFor(profile),
                profile);
        List<ScribeMcpCatalogVO.PromptMetaItem> prompts = promptResourceRegistry.buildPromptCatalogItems();
        List<ScribeMcpCatalogVO.ResourceMetaItem> resources = promptResourceRegistry.buildResourceCatalogItems();
        catalog.setPrompts(prompts);
        catalog.setTotalPrompts(prompts.size());
        catalog.setResources(resources);
        catalog.setTotalResources(resources.size());
        return catalog;
    }

    /**
     * 根据反向代理转发头解析对外访问基础地址
     *
     * @param request HTTP 请求
     * @return 如 {@code https://scribe.orccode.com}
     */
    private String resolveBaseUrl(HttpServletRequest request) {
        if (request == null) {
            return "https://scribe.orccode.com";
        }
        String proto = request.getHeader("X-Forwarded-Proto");
        String host = request.getHeader("X-Forwarded-Host");
        if (!StringUtils.hasText(host)) {
            host = request.getHeader("Host");
        }
        if (!StringUtils.hasText(host) || host.startsWith("127.0.0.1") || host.startsWith("localhost")
                || host.startsWith("nebula-")) {
            return "https://scribe.orccode.com";
        }
        String scheme = StringUtils.hasText(proto) ? proto.trim() : "https";
        return scheme + "://" + host.trim();
    }
}
