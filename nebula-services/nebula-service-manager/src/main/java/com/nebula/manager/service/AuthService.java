package com.nebula.manager.service;

import com.nebula.manager.dto.LoginRequest;
import com.nebula.manager.dto.RegisterRequest;
import com.nebula.manager.dto.TrustedLoginRequest;
import com.nebula.manager.vo.LoginResponse;
import com.nebula.system.entity.SysUser;

/**
 * 认证服务接口
 * 1. 处理用户注册、用户名密码登录（支持风控按需触发验证码与 30 天信任设备）
 * 2. 提供受信任设备免密自动续登与登出时吊销设备信任凭证能力
 *
 * @date: 2026-12-27 20:05:00
 * @author xiangqian
 */
public interface AuthService {

    /**
     * 用户注册方法
     *
     * @param request 注册请求对象，包含用户名、密码等注册信息
     * @return 创建成功的用户实体对象
     */
    SysUser register(RegisterRequest request);

    /**
     * 用户登录方法（常规登录免验证码，连续输错触发风控校验；勾选信任设备签发 30 天长会话与设备信任凭证）
     *
     * @param request 登录请求对象
     * @return 完整登录响应视图（含会话 Token 与可选设备信任凭证）
     */
    LoginResponse login(LoginRequest request);

    /**
     * 受信任设备自动续登（校验设备标识与 30 天信任凭证，免密无感续签登录会话）
     *
     * @param request 受信任设备登录请求
     * @return 续签后的登录响应视图
     */
    LoginResponse trustedLogin(TrustedLoginRequest request);

    /**
     * 退出登录并在携带信任凭证时一并吊销当前设备的信任状态
     *
     * @param request 可选的受信任设备吊销请求（可为 null）
     */
    void logout(TrustedLoginRequest request);
}
