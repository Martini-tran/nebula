package com.nebula.scribe.mcp.spi;

import java.util.Map;
import java.util.function.Function;

/**
 * 单个写作台 MCP 工具的声明式规范定义
 * 1. 统一承载工具元信息（名称、标题、操作性质、说明、JSON Schema）与实际执行器
 * 2. 既用于注册到 MCP Java SDK，也用于生成前端 MCP 文档目录接口数据
 *
 * @param name         MCP 协议内唯一工具名（snake_case）
 * @param title        中文短标题
 * @param kind         工具操作性质（只读/新增/修改）
 * @param plannedScope 预留授权范围编码（便于后续开启细粒度权限）
 * @param description  提供给大模型与文档页的详细用途与约束说明
 * @param safetyNote   安全机制说明（如乐观锁、防覆盖或零删除提示，可为空）
 * @param inputSchema  工具入参 JSON Schema 对象
 * @param handler      实际业务处理函数，接收已解析参数并返回待序列化对象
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
        Function<ScribeMcpToolArgs, Object> handler
) {
}
