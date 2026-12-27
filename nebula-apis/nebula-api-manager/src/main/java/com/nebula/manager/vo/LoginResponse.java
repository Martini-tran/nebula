package com.nebula.manager.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 登录响应视图
 * 1. 返回登录用户基础信息与 Sa-Token 会话凭证
 * 2. 当勾选「信任此设备」时附带 30 天设备信任凭证及其过期时间戳，供前端免重复登录与自动续签
 *
 * @date: 2026-12-27 20:03:00
 * @author xiangqian
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LoginResponse {

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 用户名
     */
    private String username;

    /**
     * 昵称
     */
    private String nickname;

    /**
     * 令牌名称
     */
    private String tokenName;

    /**
     * 令牌值
     */
    private String tokenValue;

    /**
     * 设备信任凭证（未勾选信任设备时为 null）
     */
    private String trustedDeviceToken;

    /**
     * 设备信任凭证到期时间戳（毫秒，未勾选信任设备时为 null）
     */
    private Long trustedDeviceExpiresAt;

    /**
     * 本次登录会话有效期（秒）
     */
    private Long tokenTimeoutSeconds;

    /**
     * 兼容既有 5 参数构造器（默认非信任设备）
     *
     * @param userId     用户ID
     * @param username   用户名
     * @param nickname   昵称
     * @param tokenName  令牌名称
     * @param tokenValue 令牌值
     */
    public LoginResponse(Long userId, String username, String nickname, String tokenName, String tokenValue) {
        this(userId, username, nickname, tokenName, tokenValue, null, null, null);
    }
}
