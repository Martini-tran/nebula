package com.nebula.scribe.mcp.protocol;

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpStatelessServerHandler;
import io.modelcontextprotocol.spec.McpError;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpStatelessServerTransport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 写作台无状态 MCP Streamable HTTP 传输层适配器
 * 1. 将 MCP Java SDK 无状态处理器接入普通 Spring MVC 控制器，使 API Key 拦截器与 UserContext 完整生效
 * 2. 统一处理 JSON-RPC 请求响应、通知 202 确认及报文损坏错误
 *
 * @date: 2026-12-26 17:48:00
 * @author xiangqian
 */
@Slf4j
public class ScribeMcpTransport implements McpStatelessServerTransport {

    /**
     * UTF-8 JSON 响应媒体类型
     */
    private static final MediaType JSON_UTF8 = new MediaType(MediaType.APPLICATION_JSON, StandardCharsets.UTF_8);

    /**
     * JSON-RPC 解析失败标准报文
     */
    private static final String PARSE_ERROR_BODY =
            "{\"jsonrpc\":\"2.0\",\"id\":null,\"error\":{\"code\":-32700,\"message\":\"无法解析的 JSON-RPC 报文\"}}";

    /**
     * MCP 协议层专用 JSON 映射器
     */
    private final McpJsonMapper jsonMapper;

    /**
     * SDK 注入的无状态服务端处理器
     */
    private volatile McpStatelessServerHandler handler;

    /**
     * 使用协议层 JSON 映射器构造传输适配器
     *
     * @param jsonMapper MCP JSON 映射器
     */
    public ScribeMcpTransport(McpJsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    /**
     * 注册 MCP 协议处理器
     *
     * @param handler SDK 无状态处理器
     */
    @Override
    public void setMcpHandler(McpStatelessServerHandler handler) {
        this.handler = handler;
    }

    /**
     * 优雅关闭传输层（无状态模式下无持久连接需释放）
     *
     * @return 空 Mono
     */
    @Override
    public Mono<Void> closeGracefully() {
        return Mono.empty();
    }

    /**
     * 处理客户端发来的单条 JSON-RPC 消息：请求返回 200 JSON，通知返回 202 Accepted
     *
     * @param body HTTP 请求原始 JSON 文本
     * @return Spring MVC 响应实体
     */
    public ResponseEntity<String> handle(String body) {
        McpSchema.JSONRPCMessage message;
        try {
            message = McpSchema.deserializeJsonRpcMessage(jsonMapper, body == null ? "" : body);
        } catch (IOException | RuntimeException e) {
            return ResponseEntity.badRequest().contentType(JSON_UTF8).body(PARSE_ERROR_BODY);
        }

        McpTransportContext context = McpTransportContext.EMPTY;
        if (message instanceof McpSchema.JSONRPCRequest request) {
            McpSchema.JSONRPCResponse response = handler.handleRequest(context, request)
                    .contextWrite(ctx -> ctx.put(McpTransportContext.KEY, context))
                    .onErrorResume(e -> Mono.just(McpSchema.JSONRPCResponse.error(request.id(), toError(e))))
                    .block();
            return ResponseEntity.ok().contentType(JSON_UTF8).body(write(response));
        }
        if (message instanceof McpSchema.JSONRPCNotification notification) {
            handler.handleNotification(context, notification)
                    .contextWrite(ctx -> ctx.put(McpTransportContext.KEY, context))
                    .onErrorResume(e -> {
                        log.warn("写作台 MCP 通知处理失败, method={}, msg={}", notification.method(), e.getMessage());
                        return Mono.empty();
                    })
                    .block();
            return ResponseEntity.status(HttpStatus.ACCEPTED).build();
        }
        return ResponseEntity.status(HttpStatus.ACCEPTED).build();
    }

    /**
     * 将协议异常或未捕获异常转换为 JSON-RPC 错误对象
     *
     * @param e 异常对象
     * @return JSON-RPC 错误体
     */
    private McpSchema.JSONRPCResponse.JSONRPCError toError(Throwable e) {
        if (e instanceof McpError mcpError && mcpError.getJsonRpcError() != null) {
            return mcpError.getJsonRpcError();
        }
        log.error("写作台 MCP 协议请求处理异常", e);
        return new McpSchema.JSONRPCResponse.JSONRPCError(McpSchema.ErrorCodes.INTERNAL_ERROR, "服务器内部错误");
    }

    /**
     * 序列化 JSON-RPC 响应报文
     *
     * @param response 响应对象
     * @return JSON 字符串
     */
    private String write(McpSchema.JSONRPCResponse response) {
        try {
            return jsonMapper.writeValueAsString(response);
        } catch (IOException e) {
            throw new IllegalStateException("写作台 MCP 响应序列化失败", e);
        }
    }
}
