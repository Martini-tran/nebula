package com.nebula.manager.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.nebula.common.captcha.service.CaptchaService;
import com.nebula.common.config.service.SysConfigService;
import com.nebula.common.core.exception.BizException;
import com.nebula.common.redis.util.RedisUtils;
import com.nebula.manager.constant.ManagerConfigKeys;
import com.nebula.manager.dto.LoginRequest;
import com.nebula.manager.dto.RegisterRequest;
import com.nebula.manager.dto.TrustedLoginRequest;
import com.nebula.manager.enums.ManagerResultCode;
import com.nebula.manager.mapper.SysRoleMapper;
import com.nebula.manager.mapper.SysUserMapper;
import com.nebula.manager.mapper.SysUserRoleMapper;
import com.nebula.manager.service.AuthService;
import com.nebula.manager.vo.LoginResponse;
import com.nebula.system.entity.SysRole;
import com.nebula.system.entity.SysUser;
import com.nebula.system.entity.SysUserRole;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;

/**
 * 认证服务实现类
 * 1. 常规用户名密码登录免滑块验证码；同一账号在 15 分钟内连续输错达到阈值后自动触发风控验证码防暴力破解
 * 2. 支持「信任此设备」：签发 30 天 Sa-Token 长会话及绑定设备 ID 的 Redis 信任凭证，支持无感续登与登出即时吊销
 * 3. 完整兼容仍显式携带 {@code captchaVerifyToken} 的既有客户端调用
 *
 * @date: 2026-12-27 20:05:00
 * @author xiangqian
 */
@Slf4j
@Service
public class AuthServiceImpl implements AuthService {

    /**
     * 触发滑块安全验证的连续登录失败次数阈值
     */
    static final int CAPTCHA_FAIL_THRESHOLD = 3;

    /**
     * 连续失败计数窗口时长（15 分钟）
     */
    static final Duration FAIL_COUNT_TTL = Duration.ofMinutes(15);

    /**
     * 普通会话有效期（24 小时）
     */
    static final long NORMAL_SESSION_TIMEOUT_SECONDS = 24L * 3600L;

    /**
     * 信任设备会话与凭证有效期（30 天）
     */
    static final long TRUSTED_DEVICE_TIMEOUT_SECONDS = 30L * 24L * 3600L;

    /**
     * 登录失败计数 Redis Key 前缀
     */
    private static final String LOGIN_FAIL_KEY_PREFIX = "auth:login:fail:";

    /**
     * 受信任设备凭证 Redis Key 前缀（后缀为凭证 SHA-256 摘要，Redis 中不存明文凭证）
     */
    private static final String TRUSTED_DEVICE_KEY_PREFIX = "auth:trusted-device:";

    /**
     * 安全随机数生成器（用于生成高熵设备信任凭证）
     */
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    /**
     * 用户数据访问层
     */
    private final SysUserMapper userMapper;

    /**
     * 系统配置服务
     */
    private final SysConfigService configService;

    /**
     * 验证码服务
     */
    private final CaptchaService captchaService;

    /**
     * 密码编码器
     */
    private final PasswordEncoder passwordEncoder;

    /**
     * Redis 工具（记录登录失败风控计数与 30 天受信任设备凭证）
     */
    private final RedisUtils redisUtils;

    /**
     * 角色数据访问层（注册时查询默认创作者角色）
     */
    private final SysRoleMapper roleMapper;

    /**
     * 用户-角色关联数据访问层（注册时绑定默认创作者角色）
     */
    private final SysUserRoleMapper userRoleMapper;

    /**
     * 构造函数注入依赖（Spring 自动装配入口）
     *
     * @param userMapper      用户数据访问层
     * @param configService   系统配置服务
     * @param captchaService  验证码服务
     * @param passwordEncoder 密码编码器
     * @param redisUtils      Redis 工具
     * @param roleMapper      角色数据访问层
     * @param userRoleMapper  用户角色关联数据访问层
     */
    @Autowired
    public AuthServiceImpl(SysUserMapper userMapper,
                           SysConfigService configService,
                           CaptchaService captchaService,
                           PasswordEncoder passwordEncoder,
                           RedisUtils redisUtils,
                           SysRoleMapper roleMapper,
                           SysUserRoleMapper userRoleMapper) {
        this.userMapper = userMapper;
        this.configService = configService;
        this.captchaService = captchaService;
        this.passwordEncoder = passwordEncoder;
        this.redisUtils = redisUtils;
        this.roleMapper = roleMapper;
        this.userRoleMapper = userRoleMapper;
    }

    /**
     * 兼容构造器（供不依赖角色表的既有单元测试使用）
     */
    public AuthServiceImpl(SysUserMapper userMapper,
                           SysConfigService configService,
                           CaptchaService captchaService,
                           PasswordEncoder passwordEncoder,
                           RedisUtils redisUtils) {
        this(userMapper, configService, captchaService, passwordEncoder, redisUtils, null, null);
    }

    /**
     * 用户注册实现方法（注册强制校验滑块验证码防止批量机刷，并自动绑定默认普通创作者角色）
     *
     * @param req 注册请求对象，包含用户名、密码等注册信息
     * @return 创建成功的用户实体对象
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysUser register(RegisterRequest req) {
        log.info("用户注册请求, username={}", req.getUsername());

        if (!configService.getBool(ManagerConfigKeys.REGISTER_ENABLED, ManagerConfigKeys.DEFAULT_REGISTER_ENABLED)) {
            log.warn("注册功能未开启，拒绝注册, username={}", req.getUsername());
            throw new BizException(ManagerResultCode.USERNAME_OR_PASSWORD_ERROR.getCode(), "注册功能未开启");
        }

        captchaService.assertVerified(req.getCaptchaType(), req.getCaptchaVerifyToken());

        validateUsername(req.getUsername());
        validatePassword(req.getPassword());

        if (userMapper.selectCount(new QueryWrapper<SysUser>().eq("username", req.getUsername())) > 0) {
            log.warn("用户名已存在, username={}", req.getUsername());
            throw new BizException(ManagerResultCode.USERNAME_EXISTS);
        }

        if (notBlank(req.getEmail())
                && userMapper.selectCount(new QueryWrapper<SysUser>().eq("email", req.getEmail())) > 0) {
            log.warn("邮箱已存在");
            throw new BizException(ManagerResultCode.EMAIL_EXISTS);
        }

        if (notBlank(req.getMobile())
                && userMapper.selectCount(new QueryWrapper<SysUser>().eq("mobile", req.getMobile())) > 0) {
            log.warn("手机号已存在");
            throw new BizException(ManagerResultCode.MOBILE_EXISTS);
        }

        SysUser user = new SysUser();
        user.setUsername(req.getUsername());
        user.setPassword(passwordEncoder.encode(req.getPassword()));
        user.setNickname(notBlank(req.getNickname()) ? req.getNickname() : req.getUsername());
        user.setEmail(notBlank(req.getEmail()) ? req.getEmail() : null);
        user.setMobile(notBlank(req.getMobile()) ? req.getMobile() : null);
        user.setStatus(1);

        userMapper.insert(user);
        assignDefaultRegisterRole(user.getId());
        log.info("用户注册成功, userId={}", user.getId());

        user.setPassword(null);
        return user;
    }

    /**
     * 为自助注册的新用户绑定默认普通角色（默认 scribe，硬拦截管理员/超管角色以防越权）
     *
     * @param userId 新建用户 ID
     */
    private void assignDefaultRegisterRole(Long userId) {
        if (roleMapper == null || userRoleMapper == null || userId == null) {
            return;
        }
        String configuredCode = configService.getOrDefault(
                ManagerConfigKeys.REGISTER_DEFAULT_ROLE_CODE,
                ManagerConfigKeys.DEFAULT_REGISTER_ROLE_CODE);
        String roleCode = notBlank(configuredCode)
                ? configuredCode.trim()
                : ManagerConfigKeys.DEFAULT_REGISTER_ROLE_CODE;

        // 安全红线：自助注册严禁分配任何管理员/超管角色
        String lower = roleCode.toLowerCase(Locale.ROOT);
        if ("super_admin".equals(lower) || "admin".equals(lower)) {
            log.error("拒绝为自助注册用户分配高危角色, roleCode={}, 已强制回退为 {}",
                    roleCode, ManagerConfigKeys.DEFAULT_REGISTER_ROLE_CODE);
            roleCode = ManagerConfigKeys.DEFAULT_REGISTER_ROLE_CODE;
        }

        SysRole role = roleMapper.selectOne(new QueryWrapper<SysRole>()
                .eq("role_code", roleCode)
                .eq("status", 1)
                .last("LIMIT 1"));
        if (role == null) {
            log.warn("未找到启用的默认注册角色, roleCode={}, userId={}", roleCode, userId);
            return;
        }

        SysUserRole rel = new SysUserRole();
        rel.setUserId(userId);
        rel.setRoleId(role.getId());
        userRoleMapper.insert(rel);
        log.info("已为新注册用户绑定默认角色, userId={}, roleCode={}, roleId={}", userId, roleCode, role.getId());
    }

    /**
     * 用户登录实现方法
     * 1. 常规登录无需滑块验证码；仅当显式携带验证码或连续输错达到风控阈值（且非受信任设备）时才校验验证码
     * 2. 勾选 {@code trustDevice = true} 时签发 30 天长会话并生成绑定 {@code deviceId} 的受信任设备凭证
     *
     * @param req 登录请求对象
     * @return 登录响应视图
     */
    @Override
    public LoginResponse login(LoginRequest req) {
        if (req == null || !notBlank(req.getUsername()) || !notBlank(req.getPassword())) {
            log.warn("用户名或密码为空，登录失败");
            throw new BizException(ManagerResultCode.USERNAME_OR_PASSWORD_ERROR);
        }

        String username = req.getUsername().trim();
        String deviceId = normalizeDeviceId(req.getDeviceId());
        boolean trustedBypass = isTrustedTokenValidForUsername(req.getTrustedDeviceToken(), deviceId, username);

        // 按需校验验证码：已传令牌则校验；未传令牌且非受信任设备且连续失败达阈值时触发风控
        if (notBlank(req.getCaptchaVerifyToken())) {
            captchaService.assertVerified(req.getCaptchaType(), req.getCaptchaVerifyToken());
        } else if (!trustedBypass && getFailCount(username) >= CAPTCHA_FAIL_THRESHOLD) {
            log.warn("账号连续登录失败触发安全验证, username={}, failCount={}", username, getFailCount(username));
            throw new BizException(ManagerResultCode.CAPTCHA_REQUIRED);
        }

        SysUser user = userMapper.selectOne(new QueryWrapper<SysUser>().eq("username", username));
        if (user == null || !passwordEncoder.matches(req.getPassword(), user.getPassword())) {
            int fails = recordLoginFailure(username);
            log.warn("用户名或密码错误, username={}, failCount={}", username, fails);
            throw new BizException(ManagerResultCode.USERNAME_OR_PASSWORD_ERROR);
        }

        if (user.getStatus() == null || user.getStatus() != 1) {
            log.warn("账号已被禁用, userId={}", user.getId());
            throw new BizException(ManagerResultCode.USER_DISABLED);
        }

        clearLoginFailures(username);

        boolean trustDevice = Boolean.TRUE.equals(req.getTrustDevice());
        long timeoutSeconds = trustDevice ? TRUSTED_DEVICE_TIMEOUT_SECONDS : NORMAL_SESSION_TIMEOUT_SECONDS;
        String deviceType = trustDevice ? "trusted" : "web";
        TokenPair tokenPair = performStpLogin(user.getId(), timeoutSeconds, deviceType, deviceId);

        String issuedTrustedToken = null;
        Long trustedExpiresAt = null;
        if (trustDevice) {
            if (!notBlank(deviceId)) {
                deviceId = "auto-" + java.util.UUID.randomUUID();
            }
            // 若旧凭证存在则轮换替换，避免残留冗余 Key
            revokeTrustedDeviceToken(req.getTrustedDeviceToken());
            issuedTrustedToken = generateTrustedToken();
            trustedExpiresAt = System.currentTimeMillis() + TRUSTED_DEVICE_TIMEOUT_SECONDS * 1000L;
            TrustedDeviceRecord record = new TrustedDeviceRecord(
                    user.getId(), user.getUsername(), deviceId, trustedExpiresAt);
            redisUtils.setObject(trustedDeviceKey(issuedTrustedToken), record, Duration.ofSeconds(TRUSTED_DEVICE_TIMEOUT_SECONDS));
        }

        log.info("用户登录成功, userId={}, trustDevice={}, timeoutSeconds={}", user.getId(), trustDevice, timeoutSeconds);
        return new LoginResponse(
                user.getId(),
                user.getUsername(),
                user.getNickname(),
                tokenPair.tokenName(),
                tokenPair.tokenValue(),
                issuedTrustedToken,
                trustedExpiresAt,
                timeoutSeconds
        );
    }

    /**
     * 受信任设备无感自动续登（校验设备 ID 与 Redis 信任凭证，签发新的 30 天 Sa-Token 并顺延设备信任期）
     *
     * @param req 受信任设备登录请求
     * @return 续签后的登录响应视图
     */
    @Override
    public LoginResponse trustedLogin(TrustedLoginRequest req) {
        if (req == null || !notBlank(req.getTrustedDeviceToken()) || !notBlank(req.getDeviceId())) {
            throw new BizException(ManagerResultCode.TRUSTED_DEVICE_INVALID);
        }
        String rawToken = req.getTrustedDeviceToken().trim();
        String deviceId = normalizeDeviceId(req.getDeviceId());
        String key = trustedDeviceKey(rawToken);
        TrustedDeviceRecord record = redisUtils.getObject(key, TrustedDeviceRecord.class);
        if (record == null || record.getUserId() == null || !deviceId.equals(record.getDeviceId())) {
            log.warn("受信任设备自动续登校验失败, deviceId={}", deviceId);
            throw new BizException(ManagerResultCode.TRUSTED_DEVICE_INVALID);
        }

        SysUser user = userMapper.selectById(record.getUserId());
        if (user == null) {
            redisUtils.delete(key);
            throw new BizException(ManagerResultCode.TRUSTED_DEVICE_INVALID);
        }
        if (user.getStatus() == null || user.getStatus() != 1) {
            redisUtils.delete(key);
            log.warn("受信任设备续登失败：账号已禁用, userId={}", user.getId());
            throw new BizException(ManagerResultCode.USER_DISABLED);
        }

        TokenPair tokenPair = performStpLogin(user.getId(), TRUSTED_DEVICE_TIMEOUT_SECONDS, "trusted", deviceId);
        long nextExpiresAt = System.currentTimeMillis() + TRUSTED_DEVICE_TIMEOUT_SECONDS * 1000L;
        record.setExpiresAt(nextExpiresAt);
        redisUtils.setObject(key, record, Duration.ofSeconds(TRUSTED_DEVICE_TIMEOUT_SECONDS));

        log.info("受信任设备自动续登成功, userId={}, deviceId={}", user.getId(), deviceId);
        return new LoginResponse(
                user.getId(),
                user.getUsername(),
                user.getNickname(),
                tokenPair.tokenName(),
                tokenPair.tokenValue(),
                rawToken,
                nextExpiresAt,
                TRUSTED_DEVICE_TIMEOUT_SECONDS
        );
    }

    /**
     * 退出登录并在传入信任凭证时同步吊销当前设备的信任记录
     *
     * @param req 可选的受信任设备吊销请求
     */
    @Override
    public void logout(TrustedLoginRequest req) {
        performStpLogout();
        if (req != null && notBlank(req.getTrustedDeviceToken())) {
            revokeTrustedDeviceToken(req.getTrustedDeviceToken());
            log.info("用户主动登出并吊销当前受信任设备凭证, deviceId={}", normalizeDeviceId(req.getDeviceId()));
        } else {
            log.info("用户主动登出");
        }
    }

    /**
     * 执行 Sa-Token 登录并预热角色/权限缓存（可由单元测试覆写）
     *
     * @param userId         用户ID
     * @param timeoutSeconds 会话有效期秒数
     * @param deviceType     登录设备类型（web / trusted）
     * @param deviceId       设备唯一标识
     * @return 令牌名与令牌值
     */
    protected TokenPair performStpLogin(Long userId, long timeoutSeconds, String deviceType, String deviceId) {
        SaLoginParameter param = new SaLoginParameter()
                .setTimeout(timeoutSeconds)
                .setDeviceType(deviceType);
        if (notBlank(deviceId)) {
            param.setDeviceId(deviceId);
        }
        StpUtil.login(userId, param);
        StpUtil.getRoleList(userId);
        StpUtil.getPermissionList(userId);
        return new TokenPair(StpUtil.getTokenName(), StpUtil.getTokenValue());
    }

    /**
     * 执行 Sa-Token 登出（可由单元测试覆写）
     */
    protected void performStpLogout() {
        if (StpUtil.isLogin()) {
            StpUtil.logout();
        }
    }

    /**
     * 判断请求附带的信任凭证是否匹配当前设备与用户名
     *
     * @param rawToken 信任凭证
     * @param deviceId 设备标识
     * @param username 用户名
     * @return 校验通过返回 true
     */
    private boolean isTrustedTokenValidForUsername(String rawToken, String deviceId, String username) {
        if (!notBlank(rawToken) || !notBlank(deviceId) || !notBlank(username)) {
            return false;
        }
        TrustedDeviceRecord record = redisUtils.getObject(trustedDeviceKey(rawToken.trim()), TrustedDeviceRecord.class);
        return record != null
                && deviceId.equals(record.getDeviceId())
                && username.equalsIgnoreCase(record.getUsername());
    }

    /**
     * 吊销指定设备信任凭证
     *
     * @param rawToken 明文设备信任凭证
     */
    private void revokeTrustedDeviceToken(String rawToken) {
        if (!notBlank(rawToken)) {
            return;
        }
        redisUtils.delete(trustedDeviceKey(rawToken.trim()));
    }

    /**
     * 查询账号当前 15 分钟窗口内的连续登录失败次数
     *
     * @param username 用户名
     * @return 失败次数
     */
    private int getFailCount(String username) {
        String raw = redisUtils.get(failCountKey(username));
        if (!notBlank(raw)) {
            return 0;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * 记录一次密码错误并刷新 15 分钟风控窗口
     *
     * @param username 用户名
     * @return 累加后的失败次数
     */
    private int recordLoginFailure(String username) {
        int next = getFailCount(username) + 1;
        redisUtils.set(failCountKey(username), String.valueOf(next), FAIL_COUNT_TTL);
        return next;
    }

    /**
     * 登录成功后清除该账号的失败计数
     *
     * @param username 用户名
     */
    private void clearLoginFailures(String username) {
        redisUtils.delete(failCountKey(username));
    }

    /**
     * 构造失败计数 Redis Key
     *
     * @param username 用户名
     * @return 键名
     */
    private String failCountKey(String username) {
        return LOGIN_FAIL_KEY_PREFIX + username.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * 构造受信任设备 Redis Key（对明文凭证做 SHA-256 哈希，防止 Redis 泄露导致凭证暴露）
     *
     * @param rawToken 明文设备信任凭证
     * @return 键名
     */
    private String trustedDeviceKey(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return TRUSTED_DEVICE_KEY_PREFIX + HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }

    /**
     * 生成 256-bit 随机 URL-safe 设备信任凭证
     *
     * @return 设备信任凭证
     */
    private String generateTrustedToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return "td_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * 规范化设备标识（截断至 64 字符防滥用）
     *
     * @param deviceId 原始设备标识
     * @return 规范化后的设备标识或空串
     */
    private String normalizeDeviceId(String deviceId) {
        if (!notBlank(deviceId)) {
            return "";
        }
        String trimmed = deviceId.trim();
        return trimmed.length() > 64 ? trimmed.substring(0, 64) : trimmed;
    }

    /**
     * 验证用户名格式
     *
     * @param username 要验证的用户名
     */
    private void validateUsername(String username) {
        if (username == null) {
            throw new BizException(ManagerResultCode.USERNAME_INVALID);
        }

        int min = configService.getInt(ManagerConfigKeys.USERNAME_MIN_LENGTH, ManagerConfigKeys.DEFAULT_USERNAME_MIN_LENGTH);
        int max = configService.getInt(ManagerConfigKeys.USERNAME_MAX_LENGTH, ManagerConfigKeys.DEFAULT_USERNAME_MAX_LENGTH);

        if (username.length() < min || username.length() > max) {
            throw new BizException(ManagerResultCode.USERNAME_INVALID,
                    String.format("用户名长度需 %d-%d 位", min, max));
        }

        if (!username.matches("^[A-Za-z][A-Za-z0-9_]*$")) {
            throw new BizException(ManagerResultCode.USERNAME_INVALID, "用户名只能由字母、数字、下划线组成且以字母开头");
        }
    }

    /**
     * 验证密码格式
     *
     * @param password 要验证的密码
     */
    private void validatePassword(String password) {
        if (password == null) {
            throw new BizException(ManagerResultCode.PASSWORD_INVALID);
        }

        int min = configService.getInt(ManagerConfigKeys.PASSWORD_MIN_LENGTH, ManagerConfigKeys.DEFAULT_PASSWORD_MIN_LENGTH);
        int max = configService.getInt(ManagerConfigKeys.PASSWORD_MAX_LENGTH, ManagerConfigKeys.DEFAULT_PASSWORD_MAX_LENGTH);

        if (password.length() < min || password.length() > max) {
            throw new BizException(ManagerResultCode.PASSWORD_INVALID,
                    String.format("密码长度需 %d-%d 位", min, max));
        }
    }

    /**
     * 检查字符串是否非空且非空白
     *
     * @param s 待检查字符串
     * @return 非空且非空白返回 true
     */
    private boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    /**
     * Sa-Token 签发结果值对象
     * 1. 封装令牌名称与令牌值，便于测试隔离
     *
     * @param tokenName  令牌名称
     * @param tokenValue 令牌值
     * @date: 2026-12-27 20:05:00
     * @author xiangqian
     */
    protected record TokenPair(
            /**
             * 令牌名称
             */
            String tokenName,
            /**
             * 令牌值
             */
            String tokenValue) {
    }

    /**
     * 存入 Redis 的受信任设备元信息
     * 1. 绑定用户ID、用户名、客户端设备ID与到期时间戳
     *
     * @date: 2026-12-27 20:05:00
     * @author xiangqian
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TrustedDeviceRecord {

        /**
         * 所属用户ID
         */
        private Long userId;

        /**
         * 所属用户名
         */
        private String username;

        /**
         * 绑定的客户端设备ID
         */
        private String deviceId;

        /**
         * 凭证到期时间戳（毫秒）
         */
        private Long expiresAt;
    }
}
