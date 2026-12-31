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
     * 当前场景工具集编码（full/writing/drama）
     */
    private String profile;

    /**
     * 已注册工具总数
     */
    private int totalTools;

    /**
     * 已注册 MCP 原生 Prompt 模板总数
     */
    private int totalPrompts;

    /**
     * 已注册 MCP 只读 Resource（含动态模板）总数
     */
    private int totalResources;

    /**
     * 按扩展提供者聚合的工具分组列表
     */
    private List<ToolGroupItem> groups;

    /**
     * MCP 原生 Prompt 模板列表（来源于共享表 ai_prompt 与内置模板）
     */
    private List<PromptMetaItem> prompts;

    /**
     * MCP 只读 Resource 与 ResourceTemplate 列表
     */
    private List<ResourceMetaItem> resources;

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
         * 是否具备破坏性或整块覆盖风险
         */
        private boolean destructiveHint;

        /**
         * 是否访问外部网络或计费模型服务
         */
        private boolean openWorldHint;

        /**
         * 入参 JSON Schema
         */
        private Map<String, Object> inputSchema;
    }

    /**
     * MCP 原生 Prompt 模板元信息条目
     * 1. 对应共享表 {@code ai_prompt} 中注册到 MCP {@code prompts/list} 的快捷斜杠模板
     *
     * @date: 2026-12-27 23:20:00
     * @author xiangqian
     */
    @Data
    public static class PromptMetaItem {

        /**
         * Prompt 唯一调用名（即 ai_prompt.prompt_code）
         */
        private String name;

        /**
         * Prompt 中文展示标题
         */
        private String title;

        /**
         * 适用场景说明
         */
        private String description;

        /**
         * 模板来源：database / builtin
         */
        private String source;

        /**
         * 模板声明的变量参数列表
         */
        private List<Map<String, Object>> arguments;
    }

    /**
     * MCP 只读 Resource 或 ResourceTemplate 元信息条目
     * 1. 供客户端及文档页发现可通过 {@code resources/read} 直接读取的只读上下文资源
     *
     * @date: 2026-12-27 23:20:00
     * @author xiangqian
     */
    @Data
    public static class ResourceMetaItem {

        /**
         * 资源 URI 或 URI 模板（如 {@code scribe://works/{workId}/bible}）
         */
        private String uri;

        /**
         * 资源唯一名称
         */
        private String name;

        /**
         * 资源中文展示标题
         */
        private String title;

        /**
         * 资源内容说明
         */
        private String description;

        /**
         * 响应 MIME 类型
         */
        private String mimeType;

        /**
         * 是否为带占位符的动态资源模板
         */
        private boolean template;
    }
}
