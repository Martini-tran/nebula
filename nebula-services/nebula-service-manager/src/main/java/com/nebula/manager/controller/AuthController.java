package com.nebula.manager.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.nebula.common.core.domain.R;
import com.nebula.manager.dto.LoginRequest;
import com.nebula.manager.dto.RegisterRequest;
import com.nebula.manager.dto.TrustedLoginRequest;
import com.nebula.manager.service.AuthService;
import com.nebula.manager.vo.LoginResponse;
import com.nebula.manager.vo.RegisterResponse;
import com.nebula.manager.vo.SessionResponse;
import com.nebula.system.entity.SysUser;
import org.springframework.web.bind.annotation.*;

/**
 * 认证控制器
 * 1. 处理用户注册、用户名密码登录（支持按需风控验证码与 30 天信任设备）
 * 2. 提供受信任设备免密自动续登、登出吊销及会话查询接口
 *
 * @date: 2026-12-27 20:05:00
 * @author xiangqian
 */
@RestController
@RequestMapping("/auth")
public class AuthController {

    /**
     * 认证服务业务层注入
     */
    private final AuthService authService;

    /**
     * 构造函数注入认证服务
     *
     * @param authService 认证服务实例
     */
    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /**
     * 用户注册接口
     *
     * @param request 注册请求对象，包含用户名、密码与验证码令牌
     * @return 注册响应结果
     */
    @PostMapping("/register")
    public R<RegisterResponse> register(@RequestBody RegisterRequest request) {
        SysUser user = authService.register(request);
        return R.success("register success",
                new RegisterResponse(user.getId(), user.getUsername(), user.getNickname()));
    }

    /**
     * 用户登录接口（常规登录免验证码，支持勾选「信任此设备」签发 30 天长会话）
     *
     * @param request 登录请求对象
     * @return 登录响应结果
     */
    @PostMapping("/login")
    public R<LoginResponse> login(@RequestBody LoginRequest request) {
        return R.success("login success", authService.login(request));
    }

    /**
     * 受信任设备无感自动续登接口
     *
     * @param request 设备标识与 30 天信任凭证
     * @return 续签后的登录响应结果
     */
    @PostMapping("/trusted-login")
    public R<LoginResponse> trustedLogin(@RequestBody TrustedLoginRequest request) {
        return R.success("trusted login success", authService.trustedLogin(request));
    }

    /**
     * 用户登出接口（可选携带当前设备信任凭证一并吊销）
     *
     * @param request 可选的受信任设备吊销请求
     * @return 登出操作结果
     */
    @PostMapping("/logout")
    public R<Void> logout(@RequestBody(required = false) TrustedLoginRequest request) {
        authService.logout(request);
        return R.success("logout success", null);
    }

    /**
     * 获取会话信息接口
     *
     * @return 会话信息响应结果
     */
    @GetMapping("/session")
    public R<SessionResponse> session() {
        boolean isLogin = StpUtil.isLogin();
        return R.success(new SessionResponse(
                isLogin,
                isLogin ? StpUtil.getLoginIdDefaultNull() : null,
                isLogin ? StpUtil.getTokenTimeout() : null));
    }
}
