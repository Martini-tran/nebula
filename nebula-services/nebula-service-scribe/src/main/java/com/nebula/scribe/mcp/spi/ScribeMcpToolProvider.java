package com.nebula.scribe.mcp.spi;

import java.util.List;

/**
 * 写作台 MCP 工具扩展提供者 SPI 接口
 * 1. 每个业务域或后续扩展插件只需实现本接口并注册为 Spring Bean，即可自动挂载到 MCP 服务端
 * 2. 提供的分组元数据与工具定义会同步暴露到前台 MCP 说明接口，实现代码与文档单一事实来源
 *
 * @date: 2026-12-26 17:45:00
 * @author xiangqian
 */
public interface ScribeMcpToolProvider {

    /**
     * 工具分组唯一标识（如 writing / plot_upload / world / drama）
     *
     * @return 分组标识
     */
    String groupId();

    /**
     * 工具分组中文展示名称
     *
     * @return 分组名称
     */
    String groupName();

    /**
     * 工具分组用途概述
     *
     * @return 分组说明
     */
    String groupDescription();

    /**
     * 分组排序权重，数值越小越靠前
     *
     * @return 排序值
     */
    int order();

    /**
     * 返回当前扩展模块提供的全部 MCP 工具规范
     *
     * @param context MCP 工具公共执行上下文（提供序列化、参数校验与访问守卫能力）
     * @return 工具规范列表
     */
    List<ScribeMcpToolSpec> provide(ScribeMcpToolContext context);
}
