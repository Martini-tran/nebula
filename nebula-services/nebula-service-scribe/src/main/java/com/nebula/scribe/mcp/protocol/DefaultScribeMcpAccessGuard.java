package com.nebula.scribe.mcp.protocol;

import cn.dev33.satoken.apikey.template.SaApiKeyUtil;
import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.stp.StpUtil;
import com.nebula.scribe.mcp.spi.ScribeMcpAccessGuard;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 默认写作台 MCP 访问守卫实现
 * 1. 当前默认 {@code nebula.scribe.mcp.enforce-scope=false}，暂不区分细粒度工具权限，有效 API Key 或登录态均可访问全量工具
 * 2. 后续开启细粒度权限时，仅需将配置改为 {@code true} 或注册自定义 {@link ScribeMcpAccessGuard} Bean 即可无痛切换
 *
 * @date: 2026-12-26 17:48:00
 * @author xiangqian
 */
@Slf4j
@Component
@ConditionalOnMissingBean(ScribeMcpAccessGuard.class)
public class DefaultScribeMcpAccessGuard implements ScribeMcpAccessGuard {

    /**
     * 是否开启按工具维度的细粒度 Scope 校验（默认关闭，暂不区分权限）
     */
    private final boolean enforceScope;

    /**
     * 构造默认访问守卫
     *
     * @param enforceScope 是否强制按工具校验 API Key Scope
     */
    public DefaultScribeMcpAccessGuard(
            @Value("${nebula.scribe.mcp.enforce-scope:false}") boolean enforceScope) {
        this.enforceScope = enforceScope;
    }

    /**
     * 返回当前是否已启用细粒度 Scope 权限控制
     *
     * @return 是否启用
     */
    @Override
    public boolean isScopeEnforced() {
        return enforceScope;
    }

    /**
     * 校验当前请求是否允许调用指定工具
     *
     * @param toolName 正在调用的工具名称
     * @param scope    工具声明的逻辑 Scope
     * @return 是否放行
     */
    @Override
    public boolean isGranted(String toolName, String scope) {
        if (!enforceScope || !StringUtils.hasText(scope)) {
            return true;
        }
        String apiKey = SaApiKeyUtil.readApiKeyValue(SaHolder.getRequest());
        boolean allowed = apiKey == null || StpUtil.isLogin() || SaApiKeyUtil.hasApiKeyScope(apiKey, scope);
        if (!allowed) {
            log.warn("MCP 工具调用因缺少授权范围被拒, tool={}, requiredScope={}", toolName, scope);
        }
        return allowed;
    }
}
