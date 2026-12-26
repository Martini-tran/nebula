package com.nebula.scribe.mcp.spi;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * MCP 工具操作性质枚举
 * 1. 映射到 MCP 协议 {@code ToolAnnotations}（只读、非破坏性、幂等性），辅助客户端确认策略
 * 2. 供前台 MCP 文档页按只读、新增、修改分类筛选展示
 *
 * @date: 2026-12-26 17:45:00
 * @author xiangqian
 */
@Getter
@RequiredArgsConstructor
public enum ScribeMcpToolKind {

    /**
     * 只读查询，不产生任何数据副作用
     */
    READ("read", "只读"),

    /**
     * 新增或追加数据，不覆盖既有主体内容
     */
    ADD("add", "新增"),

    /**
     * 修改既有数据（含幂等保存与乐观锁更新）
     */
    CHANGE("change", "修改");

    /**
     * 接口及前端筛选编码
     */
    private final String code;

    /**
     * 中文展示名称
     */
    private final String label;
}
