package com.nebula.scribe.mcp.vo;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 写作台 MCP 能力目录与接入说明响应视图
 * 1. 由后端 {@code ScribeMcpToolRegistry} 动态聚合生成，确保前台 MCP 文档页与实际注册工具始终一致
 * 2. 展示服务端版本、端点路径、当前鉴权策略、分组工具目录及各工具 JSON Schema
 *
 * @date: 2026-12-26 17:48:00
 * @author xiangqian
 */
@Data
public class ScribeMcpCatalogVO {

    /**
     * MCP 服务端名称
     */
    private String serverName;

    /**
     * MCP 服务端版本
     */
    private String serverVersion;

    /**
     * 相对路径端点（如 {@code /scribe/mcp}）
     */
    private String endpointPath;

    /**
     * 传输协议说明（Streamable HTTP 无状态）
     */
    private String transport;

    /**
     * 当前是否已开启细粒度 Scope 权限区分
     */
    private boolean scopeEnforced;

    /**
     * 当前鉴权模式说明文案
     */
    private String authSummary;

    /**
     * MCP 初始化下发给大模型的全局说明
     */
    private String instructions;

    /**
     * 已注册工具总数
     */
    private int totalTools;

    /**
     * 按扩展提供者聚合的工具分组列表
     */
    private List<ToolGroupItem> groups;

    /**
     * 工具分组条目
     * 1. 对应一个 {@code ScribeMcpToolProvider} 扩展提供者
     *
     * @date: 2026-12-26 17:48:00
     * @author xiangqian
     */
    @Data
    public static class ToolGroupItem {

        /**
         * 分组唯一标识
         */
        private String groupId;

        /**
         * 分组中文名称
         */
        private String groupName;

        /**
         * 分组用途概述
         */
        private String description;

        /**
         * 分组内包含的工具明细列表
         */
        private List<ToolMetaItem> tools;
    }

    /**
     * 单个 MCP 工具元信息条目
     * 1. 供前端目录检索、参数展示及安全机制提示使用
     *
     * @date: 2026-12-26 17:48:00
     * @author xiangqian
     */
    @Data
    public static class ToolMetaItem {

        /**
         * 工具唯一调用名称
         */
        private String name;

        /**
         * 工具中文短标题
         */
        private String title;

        /**
         * 操作性质编码：read/add/change
         */
        private String kind;

        /**
         * 操作性质中文标签
         */
        private String kindLabel;

        /**
         * 预留授权范围编码（便于后续开启细粒度权限）
         */
        private String plannedScope;

        /**
         * 工具用途与约束说明
         */
        private String description;

        /**
         * 安全防线说明（如乐观锁、防覆盖或零删除约束）
         */
        private String safetyNote;

        /**
         * 入参 JSON Schema
         */
        private Map<String, Object> inputSchema;
    }
}
