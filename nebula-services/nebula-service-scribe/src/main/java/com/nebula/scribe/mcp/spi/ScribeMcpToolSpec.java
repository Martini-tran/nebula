package com.nebula.scribe.mcp.spi;

import java.util.Map;
import java.util.function.Function;

/**
 * 单个写作台 MCP 工具的声明式规范定义
 * 1. 统一承载工具元信息（名称、标题、操作性质、说明、JSON Schema、MCP ToolAnnotations）与实际执行器
 * 2. 既用于注册到 MCP Java SDK，也用于生成前端 MCP 文档目录接口数据
 *
 * @param name            MCP 协议内唯一工具名（snake_case）
 * @param title           中文短标题
 * @param kind            工具操作性质（只读/新增/修改）
 * @param plannedScope    预留授权范围编码（便于后续开启细粒度权限）
 * @param description     提供给大模型与文档页的详细用途与约束说明
 * @param safetyNote      安全机制说明（如乐观锁、防覆盖或零删除提示，可为空）
 * @param inputSchema     工具入参 JSON Schema 对象
 * @param handler         实际业务处理函数，接收已解析参数并返回待序列化对象
 * @param destructiveHint 是否具备破坏性或整块覆盖风险（对应 MCP ToolAnnotations.destructiveHint）
 * @param idempotentHint  重复调用是否具备幂等性（对应 MCP ToolAnnotations.idempotentHint）
 * @param openWorldHint   是否会调用外部网络/计费模型接口（对应 MCP ToolAnnotations.openWorldHint）
 * @date: 2026-12-26 17:45:00
 * @author xiangqian
 */
public record ScribeMcpToolSpec(
        /**
         * MCP 协议内唯一工具名（snake_case）
         */
        String name,
        /**
         * 中文短标题
         */
        String title,
        /**
         * 工具操作性质（只读/新增/修改）
         */
        ScribeMcpToolKind kind,
        /**
         * 预留授权范围编码
         */
        String plannedScope,
        /**
         * 提供给大模型与文档页的详细用途说明
         */
        String description,
        /**
         * 安全机制提示（如乐观锁、防覆盖确认）
         */
        String safetyNote,
        /**
         * 工具入参 JSON Schema 对象
         */
        Map<String, Object> inputSchema,
        /**
         * 工具执行回调，返回值将被序列化为 JSON 文本给到客户端
         */
        Function<ScribeMcpToolArgs, Object> handler,
        /**
         * 是否具备破坏性或覆盖风险
         */
        boolean destructiveHint,
        /**
         * 是否具备幂等性
         */
        boolean idempotentHint,
        /**
         * 是否触发外部开放世界/计费 API 副作用
         */
        boolean openWorldHint
) {

    /**
     * 向后兼容 8 参数构造器：只读工具默认标记幂等、非破坏性、非外部副作用
     *
     * @param name         工具唯一名
     * @param title        中文标题
     * @param kind         操作性质
     * @param plannedScope 预留 Scope
     * @param description  工具描述
     * @param safetyNote   安全提示
     * @param inputSchema  入参 Schema
     * @param handler      执行函数
     */
    public ScribeMcpToolSpec(String name,
                             String title,
                             ScribeMcpToolKind kind,
                             String plannedScope,
                             String description,
                             String safetyNote,
                             Map<String, Object> inputSchema,
                             Function<ScribeMcpToolArgs, Object> handler) {
        this(name, title, kind, plannedScope, description, safetyNote, inputSchema, handler,
                false, kind == ScribeMcpToolKind.READ, false);
    }

    /**
     * 返回附加精准 MCP ToolAnnotations 标注的新实例
     *
     * @param destructive 是否存在删除/整块覆盖风险
     * @param idempotent  是否幂等
     * @param openWorld   是否访问外部网络或计费模型服务
     * @return 更新标注后的工具规范
     */
    public ScribeMcpToolSpec withAnnotations(boolean destructive, boolean idempotent, boolean openWorld) {
        return new ScribeMcpToolSpec(
                name, title, kind, plannedScope, description, safetyNote, inputSchema, handler,
                destructive, idempotent, openWorld);
    }
}
