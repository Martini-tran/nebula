package com.nebula.scribe.mcp.controller;

import cn.dev33.satoken.apikey.annotation.SaCheckApiKey;
import com.nebula.common.core.domain.R;
import com.nebula.scribe.mcp.protocol.ScribeMcpConfig;
import com.nebula.scribe.mcp.protocol.ScribeMcpPromptResourceRegistry;
import com.nebula.scribe.mcp.protocol.ScribeMcpTelemetry;
import com.nebula.scribe.mcp.protocol.ScribeMcpToolRegistry;
import com.nebula.scribe.mcp.protocol.ScribeMcpTransport;
import com.nebula.scribe.mcp.vo.ScribeMcpCatalogVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
 * 1. {@code POST /scribe/mcp} 承接 Streamable HTTP 无状态 JSON-RPC 2.0 报文，当前暂不限制细粒度 Scope，有效 API Key 或登录态均可接入
 * 2. {@code GET /scribe/mcp/catalog} 向前台「MCP 接入」说明页输出由注册中心动态生成的工具、原生 Prompts 与只读 Resources 清单
 *
 * @date: 2026-12-26 17:48:00
 * @author xiangqian
 */
@RestController
@RequestMapping("/mcp")
@RequiredArgsConstructor
public class ScribeMcpController {

    /**
     * MCP 协议传输适配器
     */
    private final ScribeMcpTransport transport;

    /**
     * MCP 工具注册中心
     */
    private final ScribeMcpToolRegistry registry;

    /**
     * MCP 原生 Prompts 与只读 Resources 注册中心
     */
    private final ScribeMcpPromptResourceRegistry promptResourceRegistry;

    /**
     * MCP 调用观测与 Token 统计组件
     */
    @Autowired(required = false)
    private ScribeMcpTelemetry telemetry;

    /**
     * 处理 MCP 客户端 JSON-RPC 请求与通知
     *
     * @param body 原始 JSON-RPC 请求体
     * @return JSON-RPC 响应或 202 Accepted
     */
    @PostMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @SaCheckApiKey
    public ResponseEntity<String> message(@RequestBody(required = false) String body) {
        return transport.handle(body);
    }

    /**
     * MCP 服务端推送流占位：无状态模式下按规范返回 405 Method Not Allowed
     *
     * @return 405 响应（含 Allow: POST）
     */
    @GetMapping
    @SaCheckApiKey
    public ResponseEntity<Void> stream() {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).allow(HttpMethod.POST).build();
    }

    /**
     * 获取写作台 MCP 实时能力目录与接入说明（供前台页面展示）
     *
     * @return MCP 目录响应视图
     */
    @GetMapping("/catalog")
    public R<ScribeMcpCatalogVO> catalog() {
        ScribeMcpCatalogVO catalog = registry.buildCatalog(
                ScribeMcpConfig.SERVER_NAME,
                ScribeMcpConfig.SERVER_VERSION,
                ScribeMcpConfig.ENDPOINT_PATH,
                ScribeMcpConfig.INSTRUCTIONS);
        List<ScribeMcpCatalogVO.PromptMetaItem> prompts = promptResourceRegistry.buildPromptCatalogItems();
        List<ScribeMcpCatalogVO.ResourceMetaItem> resources = promptResourceRegistry.buildResourceCatalogItems();
        catalog.setPrompts(prompts);
        catalog.setTotalPrompts(prompts.size());
        catalog.setResources(resources);
        catalog.setTotalResources(resources.size());
        return R.success(catalog);
    }

    /**
     * 查询写作台 MCP 工具调用观测指标与最近调用轨迹（含耗时、失败率、返回估算 Token）
     *
     * @param recentLimit 返回最近轨迹条数，默认 20
     * @return 指标快照
     */
    @GetMapping("/metrics")
    @SaCheckApiKey
    public R<Map<String, Object>> metrics(@RequestParam(defaultValue = "20") int recentLimit) {
        if (telemetry == null) {
            return R.success(Map.of("totalCalls", 0, "totalErrors", 0, "totalEstimatedTokens", 0));
        }
        return R.success(telemetry.snapshot(recentLimit));
    }
}
