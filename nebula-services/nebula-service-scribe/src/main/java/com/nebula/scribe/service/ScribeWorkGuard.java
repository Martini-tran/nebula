package com.nebula.scribe.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.constant.SecurityConstants;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.entity.ScribeWork;
import com.nebula.scribe.mapper.ScribeWorkMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 作品归属校验：卷、章节等子资源都不冗余 user_id，统一先过这一关
 * <p>管理员账号（如 {@code admin}/{@code nebula} 或具备 {@code SUPER_ADMIN}/{@code ADMIN} 角色）
 * 可跨作者查看与协作所有用户的作品，同时兼容网页登录态与 MCP OAuth / API Key 鉴权。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ScribeWorkGuard {

    private static final long ADMIN_CACHE_TTL_MS = 5 * 60 * 1000L;

    private final ScribeWorkMapper workMapper;

    /**
     * 可选 JdbcTemplate，用于在 API Key / OAuth 场景（UserContext 未携带角色列表）下回查 sys_user / sys_role
     */
    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    private final Map<Long, CachedAdminStatus> adminCache = new ConcurrentHashMap<>();

    /**
     * 判断指定用户是否具备管理员全局作品访问权限
     *
     * @param userId 用户ID
     * @return true 表示管理员（可访问全部用户作品）
     */
    public boolean isAdmin(Long userId) {
        if (userId == null) {
            return false;
        }
        // 1. 登录态快速判定：内置超管 ID=1 或角色含 SUPER_ADMIN / admin / ADMIN
        if (Long.valueOf(1L).equals(userId)
                || UserContext.hasRole(SecurityConstants.ROLE_SUPER_ADMIN)
                || UserContext.hasRole("ADMIN")
                || UserContext.hasRole("admin")) {
            return true;
        }
        // 2. API Key / OAuth 场景无角色上下文，按 5 分钟缓存回查数据库用户名与角色
        CachedAdminStatus cached = adminCache.get(userId);
        long now = System.currentTimeMillis();
        if (cached != null && now < cached.expiresAtMs()) {
            return cached.admin();
        }
        boolean admin = queryAdminFromDb(userId);
        adminCache.put(userId, new CachedAdminStatus(admin, now + ADMIN_CACHE_TTL_MS));
        return admin;
    }

    /**
     * 按「id + 当前用户」取作品；管理员可跨作者访问全部作品，普通用户访问他人作品或不存在一律 404
     */
    public ScribeWork requireOwnedWork(Long workId) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BizException(HttpStatus.UNAUTHORIZED, "未获取到当前用户");
        }
        boolean admin = isAdmin(userId);
        ScribeWork work = workId == null ? null : workMapper.selectOne(new LambdaQueryWrapper<ScribeWork>()
                .eq(ScribeWork::getId, workId)
                .eq(!admin, ScribeWork::getUserId, userId));
        if (work == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "作品不存在");
        }
        return work;
    }

    private boolean queryAdminFromDb(Long userId) {
        if (jdbcTemplate == null) {
            return false;
        }
        try {
            Integer hit = jdbcTemplate.queryForObject(
                    "SELECT COUNT(1) FROM sys_user u "
                            + "LEFT JOIN sys_user_role ur ON ur.user_id = u.id "
                            + "LEFT JOIN sys_role r ON r.id = ur.role_id AND r.deleted = 0 "
                            + "WHERE u.id = ? AND u.deleted = 0 "
                            + "AND (LOWER(u.username) IN ('admin', 'nebula') "
                            + "OR UPPER(r.role_code) IN ('SUPER_ADMIN', 'ADMIN'))",
                    Integer.class,
                    userId);
            return hit != null && hit > 0;
        } catch (Exception e) {
            log.debug("回查管理员身份失败，降级按普通用户处理, userId={}, err={}", userId, e.getMessage());
            return false;
        }
    }

    private record CachedAdminStatus(boolean admin, long expiresAtMs) {
    }
}
