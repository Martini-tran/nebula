package com.nebula.manager.dto;

import lombok.Data;

/**
 * 登录请求DTO
 */
@Data
public class LoginRequest {

    /**
     * 用户名
     */
    private String username;

    /**
     * 密码
     */
    private String password;

    /**
     * 验证码类型
     */
    private String captchaType;

    /**
     * 验证码校验令牌（常规登录免传；触发风控或旧客户端时传入）
     */
    private String captchaVerifyToken;

    /**
     * 是否信任当前设备（勾选后签发 30 天免重复登录会话与设备信任凭证）
     */
    private Boolean trustDevice;

    /**
     * 客户端持久化设备标识（用于绑定信任设备，防止凭证跨设备复用）
     */
    private String deviceId;

    /**
     * 已保存的设备信任凭证（可选，存在且有效时可免除风控验证码）
     */
    private String trustedDeviceToken;
}
