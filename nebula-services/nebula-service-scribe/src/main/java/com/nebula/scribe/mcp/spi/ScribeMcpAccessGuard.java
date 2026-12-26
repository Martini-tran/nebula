package com.nebula.scribe.mcp.spi;

/**
 * 写作台 MCP 访问与授权校验扩展接口
 * 1. 将工具调用前的权限判断从工具实现中解耦，支持按需切换开放策略或细粒度 Scope 策略
 * 2. 后续业务区分角色或租户权限时，仅需替换此接口实现 Bean 即可，无需改动任何工具提供者
 *
 * @date: 2026-12-26 17:45:00
 * @author xiangqian
 */
public interface ScribeMcpAccessGuard {

    /**
     * 当前是否已启用细粒度 Scope 权限区分
     *
     * @return true 表示已强制按工具校验 Scope，false 表示暂不区分细粒度权限
     */
    boolean isScopeEnforced();

    /**
     * 判断当前请求是否有权调用目标工具或执行指定 Scope 对应的操作
     *
     * @param toolName 正在调用的工具名
     * @param scope    工具声明的逻辑 Scope（可为空）
     * @return 是否允许放行
     */
    boolean isGranted(String toolName, String scope);
}
