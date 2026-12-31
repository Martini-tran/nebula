package com.nebula.scribe.mcp.protocol;

import com.nebula.scribe.mcp.spi.ScribeMcpProfile;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.McpStatelessSyncServer;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.EnumMap;
import java.util.Map;

/**
 * 写作台多场景 MCP Profile 路由器
 * 1. 按 {@link ScribeMcpProfile}（{@code full / writing / drama}）路由到各自裁剪后的无状态 MCP 服务端实例
 * 2. {@code full} 模式复用主 {@code scribeMcpTransport} Bean，其余裁剪模式独立维护无状态传输并在销毁时优雅关闭
 *
 * @date: 2026-12-31 17:34:00
 * @author xiangqian
 */
@Slf4j
@Component
public class ScribeMcpServerRouter {

    /**
     * 各场景对应的传输适配器映射
     */
    private final Map<ScribeMcpProfile, ScribeMcpTransport> transports = new EnumMap<>(ScribeMcpProfile.class);

    /**
     * 由本路由器托管生命周期的裁剪版服务端实例映射
     */
    private final Map<ScribeMcpProfile, McpStatelessSyncServer> managedServers = new EnumMap<>(ScribeMcpProfile.class);

    /**
     * 装配全量及裁剪场景的无状态 MCP 传输映射
     *
     * @param fullTransport          全量模式主传输适配器 Bean
     * @param registry               工具注册中心
     * @param promptResourceRegistry 原生 Prompts 与 Resources 注册中心
     */
    public ScribeMcpServerRouter(ScribeMcpTransport fullTransport,
                                 ScribeMcpToolRegistry registry,
                                 ScribeMcpPromptResourceRegistry promptResourceRegistry) {
        transports.put(ScribeMcpProfile.FULL, fullTransport);
        for (ScribeMcpProfile profile : ScribeMcpProfile.values()) {
            if (profile == ScribeMcpProfile.FULL) {
                continue;
            }
            ScribeMcpTransport subTransport = new ScribeMcpTransport(new JacksonMcpJsonMapper(JsonMapper.shared()));
            McpStatelessSyncServer subServer = ScribeMcpConfig.buildServerForProfile(
                    subTransport, registry, promptResourceRegistry, profile);
            transports.put(profile, subTransport);
            managedServers.put(profile, subServer);
            log.info("写作台 MCP 场景实例已就绪, profile={}, toolCount={}",
                    profile.getCode(), registry.specifications(profile).size());
        }
    }

    /**
     * 根据 profile 参数路由处理单条 JSON-RPC 报文
     *
     * @param rawProfile 可选场景编码（空或未知值回退全量）
     * @param body       JSON-RPC 请求体
     * @return HTTP 响应
     */
    public ResponseEntity<String> dispatch(String rawProfile, String body) {
        ScribeMcpProfile profile = ScribeMcpProfile.resolve(rawProfile);
        ScribeMcpTransport transport = transports.getOrDefault(profile, transports.get(ScribeMcpProfile.FULL));
        return transport.handle(body);
    }

    /**
     * 容器关闭时优雅释放托管的裁剪场景 MCP 服务端
     */
    @PreDestroy
    public void destroy() {
        for (McpStatelessSyncServer server : managedServers.values()) {
            try {
                server.close();
            } catch (Exception e) {
                log.debug("关闭裁剪场景 MCP 服务端时忽略异常: {}", e.getMessage());
            }
        }
    }
}
