package com.nebula.manager.service.impl;

import com.nebula.common.captcha.model.CaptchaCheckRequest;
import com.nebula.common.captcha.model.CaptchaGetRequest;
import com.nebula.common.captcha.service.CaptchaService;
import com.nebula.common.core.exception.BizException;
import com.nebula.common.redis.util.RedisUtils;
import com.nebula.manager.dto.LoginRequest;
import com.nebula.manager.dto.TrustedLoginRequest;
import com.nebula.manager.enums.ManagerResultCode;
import com.nebula.manager.mapper.SysUserMapper;
import com.nebula.manager.vo.LoginResponse;
import com.nebula.system.entity.SysUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 认证服务单元测试（覆盖免验证码登录、连续输错风控触发、30 天受信任设备续登与登出吊销）
 * 1. 验证正常首次登录无需滑块验证码即可通过
 * 2. 验证连续输错 3 次后触发 {@link ManagerResultCode#CAPTCHA_REQUIRED}，通过验证码后清零计数
 * 3. 验证勾选信任设备签发凭证、同设备自动续登、跨设备拒绝及登出吊销行为
 *
 * @date: 2026-12-27 20:08:00
 * @author xiangqian
 */
class AuthServiceImplTest {

    private PasswordEncoder passwordEncoder;
    private Map<String, Object> fakeRedis;
    private AtomicInteger captchaVerifyCalls;
    private AuthServiceImpl authService;
    private SysUser activeUser;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        fakeRedis = new ConcurrentHashMap<>();
        captchaVerifyCalls = new AtomicInteger(0);

        activeUser = new SysUser();
        activeUser.setId(42L);
        activeUser.setUsername("nebula");
        activeUser.setNickname("星云作者");
        activeUser.setPassword(passwordEncoder.encode("Secret@123"));
        activeUser.setStatus(1);

        SysUserMapper userMapper = (SysUserMapper) Proxy.newProxyInstance(
                SysUserMapper.class.getClassLoader(),
                new Class<?>[]{SysUserMapper.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "selectOne" -> activeUser;
                    case "selectById" -> Long.valueOf(42L).equals(args[0]) ? activeUser : null;
                    default -> null;
                }
        );

        CaptchaService captchaService = new CaptchaService() {
            @Override
            public Map<String, Object> get(CaptchaGetRequest request, String clientIp) {
                return Map.of();
            }

            @Override
            public Map<String, Object> check(CaptchaCheckRequest request, String clientIp) {
                return Map.of();
            }

            @Override
            public void assertVerified(String captchaType, String verifyToken) {
                captchaVerifyCalls.incrementAndGet();
                if (!"valid-token".equals(verifyToken)) {
                    throw new BizException(ManagerResultCode.CAPTCHA_VERIFY_FAILED);
                }
            }
        };

        RedisUtils redisUtils = new RedisUtils(null, null, "") {
            @Override
            public void set(String key, String value, Duration ttl) {
                fakeRedis.put(key, value);
            }

            @Override
            public String get(String key) {
                Object v = fakeRedis.get(key);
                return v instanceof String s ? s : null;
            }

            @Override
            public <T> void setObject(String key, T value, Duration ttl) {
                fakeRedis.put(key, value);
            }

            @Override
            @SuppressWarnings("unchecked")
            public <T> T getObject(String key, Class<T> type) {
                Object v = fakeRedis.get(key);
                return type.isInstance(v) ? (T) v : null;
            }

            @Override
            public Boolean delete(String key) {
                return fakeRedis.remove(key) != null;
            }
        };

        authService = new AuthServiceImpl(userMapper, null, captchaService, passwordEncoder, redisUtils) {
            @Override
            protected TokenPair performStpLogin(Long userId, long timeoutSeconds, String deviceType, String deviceId) {
                return new TokenPair("Authorization", "tok-" + deviceType + "-" + timeoutSeconds);
            }

            @Override
            protected void performStpLogout() {
                // 测试隔离，无需 Sa-Token 上下文
            }
        };
    }

    @Test
    void normalLoginShouldSucceedWithoutCaptcha() {
        LoginRequest req = new LoginRequest();
        req.setUsername("nebula");
        req.setPassword("Secret@123");
        req.setTrustDevice(false);
        req.setDeviceId("dev-001");

        LoginResponse res = authService.login(req);

        assertEquals(42L, res.getUserId());
        assertEquals("tok-web-86400", res.getTokenValue());
        assertEquals(AuthServiceImpl.NORMAL_SESSION_TIMEOUT_SECONDS, res.getTokenTimeoutSeconds());
        assertNull(res.getTrustedDeviceToken());
        assertEquals(0, captchaVerifyCalls.get());
    }

    @Test
    void consecutiveFailuresShouldTriggerCaptchaAndResetOnSuccess() {
        LoginRequest badReq = new LoginRequest();
        badReq.setUsername("nebula");
        badReq.setPassword("WrongPass");

        for (int i = 0; i < AuthServiceImpl.CAPTCHA_FAIL_THRESHOLD; i++) {
            BizException ex = assertThrows(BizException.class, () -> authService.login(badReq));
            assertEquals(ManagerResultCode.USERNAME_OR_PASSWORD_ERROR.getCode(), ex.getCode());
        }

        // 第 4 次无验证码尝试直接要求滑块验证
        LoginRequest retryWithoutCaptcha = new LoginRequest();
        retryWithoutCaptcha.setUsername("nebula");
        retryWithoutCaptcha.setPassword("Secret@123");
        BizException captchaEx = assertThrows(BizException.class, () -> authService.login(retryWithoutCaptcha));
        assertEquals(ManagerResultCode.CAPTCHA_REQUIRED.getCode(), captchaEx.getCode());

        // 携带验证码令牌登录后放行并清零失败计数
        retryWithoutCaptcha.setCaptchaType("blockPuzzle");
        retryWithoutCaptcha.setCaptchaVerifyToken("valid-token");
        LoginResponse ok = authService.login(retryWithoutCaptcha);
        assertEquals(42L, ok.getUserId());
        assertEquals(1, captchaVerifyCalls.get());

        // 清零后再次登录免验证码
        LoginRequest next = new LoginRequest();
        next.setUsername("nebula");
        next.setPassword("Secret@123");
        assertNotNull(authService.login(next));
        assertEquals(1, captchaVerifyCalls.get());
    }

    @Test
    void trustedDeviceShouldRenewSessionAndRevokeOnLogout() {
        LoginRequest req = new LoginRequest();
        req.setUsername("nebula");
        req.setPassword("Secret@123");
        req.setTrustDevice(true);
        req.setDeviceId("dev-macbook");

        LoginResponse res = authService.login(req);
        assertNotNull(res.getTrustedDeviceToken());
        assertTrue(res.getTrustedDeviceToken().startsWith("td_"));
        assertNotNull(res.getTrustedDeviceExpiresAt());
        assertEquals(AuthServiceImpl.TRUSTED_DEVICE_TIMEOUT_SECONDS, res.getTokenTimeoutSeconds());
        assertEquals("tok-trusted-2592000", res.getTokenValue());

        // 换设备 ID 伪造续登必须被拒绝
        TrustedLoginRequest wrongDevice = new TrustedLoginRequest();
        wrongDevice.setDeviceId("dev-attacker");
        wrongDevice.setTrustedDeviceToken(res.getTrustedDeviceToken());
        BizException mismatch = assertThrows(BizException.class, () -> authService.trustedLogin(wrongDevice));
        assertEquals(ManagerResultCode.TRUSTED_DEVICE_INVALID.getCode(), mismatch.getCode());

        // 同设备自动续登成功
        TrustedLoginRequest renewReq = new TrustedLoginRequest();
        renewReq.setDeviceId("dev-macbook");
        renewReq.setTrustedDeviceToken(res.getTrustedDeviceToken());
        LoginResponse renewed = authService.trustedLogin(renewReq);
        assertEquals(42L, renewed.getUserId());
        assertEquals("tok-trusted-2592000", renewed.getTokenValue());

        // 登出后吊销信任凭证，续登失效
        authService.logout(renewReq);
        BizException afterLogout = assertThrows(BizException.class, () -> authService.trustedLogin(renewReq));
        assertEquals(ManagerResultCode.TRUSTED_DEVICE_INVALID.getCode(), afterLogout.getCode());
    }
}
