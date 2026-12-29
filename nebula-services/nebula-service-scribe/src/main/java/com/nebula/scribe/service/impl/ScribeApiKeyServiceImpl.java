package com.nebula.scribe.service.impl;

import cn.dev33.satoken.apikey.model.ApiKeyModel;
import cn.dev33.satoken.apikey.template.SaApiKeyUtil;
import cn.dev33.satoken.dao.SaTokenDao;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.crypto.AesUtil;
import com.nebula.common.core.exception.BizException;
import com.nebula.common.security.apikey.ApiKeyMasker;
import com.nebula.scribe.dto.ScribeApiKeyCreateRequest;
import com.nebula.scribe.mapper.ScribeApiKeyMapper;
import com.nebula.scribe.mcp.spi.ScribeMcpScopes;
import com.nebula.scribe.service.ScribeApiKeyService;
import com.nebula.scribe.vo.ScribeApiKeyCreatedVO;
import com.nebula.scribe.vo.ScribeApiKeyVO;
import com.nebula.system.entity.SysApiKey;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * 作者自助 SK（API Key）管理服务实现
 * 1. 复用平台统一 {@code sys_api_key} 表、AES 加密及 Sa-Token API Key Redis 协议，创建的 SK 可直接通过网关与 MCP 鉴权
 * 2. 严格限定自助签发仅限当前登录作者名下且 Scope 锁定在 {@code scribe:*} 白名单内，严禁打印明文密钥日志
 *
 * @date: 2026-12-26 18:16:00
 * @author xiangqian
 */
@Slf4j
@Service
public class ScribeApiKeyServiceImpl implements ScribeApiKeyService {

    /**
     * 启用状态常量
     */
    private static final int STATUS_ENABLED = 1;

    /**
     * 禁用状态常量
     */
    private static final int STATUS_DISABLED = 0;

    /**
     * 单用户写作台最多持有有效 SK 数量上限
     */
    private static final int MAX_KEYS_PER_USER = 20;

    /**
     * 允许作者自助签发的写作台 Scope 白名单
     */
    private static final List<String> DEFAULT_SCRIBE_SCOPES = List.of(
            ScribeMcpScopes.READ,
            ScribeMcpScopes.CHAPTER_WRITE,
            ScribeMcpScopes.LORE_WRITE,
            ScribeMcpScopes.DRAMA_WRITE);

    /**
     * 白名单快速查找集合
     */
    private static final Set<String> ALLOWED_SCRIBE_SCOPES = Set.copyOf(DEFAULT_SCRIBE_SCOPES);

    /**
     * Scope 逗号分隔符
     */
    private static final String SCOPE_SEPARATOR = ",";

    /**
     * 共享 API Key 表数据访问接口
     */
    private final ScribeApiKeyMapper apiKeyMapper;

    /**
     * 与管理端一致的 AES 加密密钥
     */
    private final String secret;

    /**
     * 构造写作台 SK 服务
     *
     * @param apiKeyMapper API Key 数据访问接口
     * @param secret       AES 加密密钥
     */
    public ScribeApiKeyServiceImpl(
            ScribeApiKeyMapper apiKeyMapper,
            @Value("${nebula.security.api-key.secret:nebula-ai-profile-default-secret}") String secret) {
        this.apiKeyMapper = apiKeyMapper;
        this.secret = secret;
    }

    /**
     * 列出当前作者名下所有写作台 SK（按创建时间倒序，仅含脱敏掩码）
     *
     * @return SK 列表
     */
    @Override
    public List<ScribeApiKeyVO> listMine() {
        Long userId = requireUserId();
        List<SysApiKey> rows = apiKeyMapper.selectList(
                new LambdaQueryWrapper<SysApiKey>()
                        .eq(SysApiKey::getUserId, userId)
                        .orderByDesc(SysApiKey::getCreateTime)
                        .orderByDesc(SysApiKey::getId));
        return rows.stream()
                .filter(this::isScribeKey)
                .map(this::toVO)
                .toList();
    }

    /**
     * 为当前作者签发新的写作台 SK，同步落库并写入 Sa-Token Redis 缓存
     *
     * @param req 创建请求体
     * @return 包含一次性明文密钥的响应视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ScribeApiKeyCreatedVO createMine(ScribeApiKeyCreateRequest req) {
        return createForUser(requireUserId(), req);
    }

    /**
     * 为指定作者签发写作台 SK（同时供作者自助创建与远程 MCP OAuth 2.0 换取 Bearer Token 复用）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ScribeApiKeyCreatedVO createForUser(Long userId, ScribeApiKeyCreateRequest req) {
        if (req == null || !StringUtils.hasText(req.getName())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "密钥名称不能为空");
        }
        if (userId == null) {
            throw new BizException(HttpStatus.UNAUTHORIZED, "未获取到目标作者身份");
        }

        long existingCount = apiKeyMapper.selectList(
                        new LambdaQueryWrapper<SysApiKey>().eq(SysApiKey::getUserId, userId))
                .stream()
                .filter(this::isScribeKey)
                .count();
        if (existingCount >= MAX_KEYS_PER_USER) {
            throw new BizException(HttpStatus.BAD_REQUEST, "单账号最多创建 " + MAX_KEYS_PER_USER + " 把写作台 SK，请先吊销不再使用的密钥");
        }

        List<String> scopes = normalizeAllowedScopes(req.getScopes());
        LocalDateTime expireTime = req.getExpireDays() != null
                ? LocalDateTime.now().plusDays(req.getExpireDays())
                : null;

        String plainKey = generatePlainKey(userId);

        SysApiKey entity = new SysApiKey();
        entity.setUserId(userId);
        entity.setName(req.getName().trim());
        entity.setApiKey(AesUtil.encrypt(plainKey, secret));
        entity.setKeyMask(ApiKeyMasker.mask(plainKey));
        entity.setScopes(String.join(SCOPE_SEPARATOR, scopes));
        entity.setExpireTime(expireTime);
        entity.setStatus(STATUS_ENABLED);
        entity.setRemark(StringUtils.hasText(req.getRemark()) ? req.getRemark().trim() : null);
        entity.setCreateTime(LocalDateTime.now());
        apiKeyMapper.insert(entity);

        saveToCache(toModel(entity, plainKey));
        log.info("写作台作者自助 SK 已签发, id={}, userId={}, mask={}, scopes={}",
                entity.getId(), userId, entity.getKeyMask(), scopes);

        ScribeApiKeyCreatedVO vo = new ScribeApiKeyCreatedVO();
        fillVO(vo, entity);
        vo.setApiKey(plainKey);
        return vo;
    }

    /**
     * 切换当前作者名下指定 SK 的启用/禁用状态并同步 Redis
     *
     * @param id     密钥ID
     * @param status 目标状态：1启用、0禁用
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long id, Integer status) {
        if (status == null || (status != STATUS_DISABLED && status != STATUS_ENABLED)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "状态值非法，仅支持 1（启用）或 0（禁用）");
        }
        SysApiKey entity = requireOwnedScribeKey(id);
        entity.setStatus(status);
        apiKeyMapper.updateById(entity);

        String plainKey = AesUtil.decrypt(entity.getApiKey(), secret);
        saveToCache(toModel(entity, plainKey));
        log.info("写作台 SK 状态已变更, id={}, userId={}, status={}", entity.getId(), entity.getUserId(), status);
    }

    /**
     * 吊销并逻辑删除当前作者名下指定 SK，同时立即从 Redis 移除
     *
     * @param id 密钥ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void revoke(Long id) {
        SysApiKey entity = requireOwnedScribeKey(id);
        apiKeyMapper.deleteById(entity.getId());
        String plainKey = AesUtil.decrypt(entity.getApiKey(), secret);
        deleteFromCache(plainKey);
        log.info("写作台 SK 已吊销删除, id={}, userId={}, mask={}",
                entity.getId(), entity.getUserId(), entity.getKeyMask());
    }

    /**
     * 生成新随机明文密钥（独立方法便于单元测试打桩）
     *
     * @param userId 归属用户ID
     * @return 新生成的 AK- 前缀明文密钥
     */
    protected String generatePlainKey(Long userId) {
        return SaApiKeyUtil.createApiKeyModel(userId).getApiKey();
    }

    /**
     * 将密钥状态写入 Sa-Token Redis 缓存（独立方法便于单元测试打桩）
     *
     * @param model Sa-Token API Key 模型
     */
    protected void saveToCache(ApiKeyModel model) {
        SaApiKeyUtil.saveApiKey(model);
    }

    /**
     * 从 Sa-Token Redis 缓存立即移除密钥（独立方法便于单元测试打桩）
     *
     * @param plainKey 明文密钥
     */
    protected void deleteFromCache(String plainKey) {
        SaApiKeyUtil.deleteApiKey(plainKey);
    }

    /**
     * 获取当前登录作者 ID
     *
     * @return 作者 ID
     */
    private Long requireUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BizException(HttpStatus.UNAUTHORIZED, "未获取到当前登录用户");
        }
        return userId;
    }

    /**
     * 校验目标密钥存在、属于当前登录作者且为写作台密钥
     *
     * @param id 密钥ID
     * @return 密钥实体
     */
    private SysApiKey requireOwnedScribeKey(Long id) {
        Long userId = requireUserId();
        SysApiKey entity = id == null ? null : apiKeyMapper.selectOne(
                new LambdaQueryWrapper<SysApiKey>()
                        .eq(SysApiKey::getId, id)
                        .eq(SysApiKey::getUserId, userId));
        if (entity == null || !isScribeKey(entity)) {
            throw new BizException(HttpStatus.NOT_FOUND, "密钥不存在或无权操作");
        }
        return entity;
    }

    /**
     * 判断一条密钥记录是否属于写作台自助密钥（全部 Scope 均在 scribe:* 白名单内）
     *
     * @param entity 密钥实体
     * @return 是否为写作台密钥
     */
    private boolean isScribeKey(SysApiKey entity) {
        List<String> scopes = splitScopes(entity.getScopes());
        return !scopes.isEmpty() && ALLOWED_SCRIBE_SCOPES.containsAll(scopes);
    }

    /**
     * 规范并校验用户选择的写作台 Scope（为空则默认授予全部 4 项写作台 Scope）
     *
     * @param raw 原始 Scope 列表
     * @return 合法的写作台 Scope 列表
     */
    private List<String> normalizeAllowedScopes(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return DEFAULT_SCRIBE_SCOPES;
        }
        List<String> cleaned = raw.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .toList();
        if (cleaned.isEmpty()) {
            return DEFAULT_SCRIBE_SCOPES;
        }
        for (String scope : cleaned) {
            if (!ALLOWED_SCRIBE_SCOPES.contains(scope)) {
                throw new BizException(HttpStatus.FORBIDDEN, "写作台自助密钥不支持授予该范围: " + scope);
            }
        }
        return cleaned;
    }

    /**
     * 构造 Sa-Token 运行时缓存模型
     *
     * @param entity   库实体
     * @param plainKey 明文密钥
     * @return ApiKeyModel
     */
    private ApiKeyModel toModel(SysApiKey entity, String plainKey) {
        ApiKeyModel model = new ApiKeyModel()
                .setApiKey(plainKey)
                .setLoginId(entity.getUserId())
                .setTitle(entity.getName())
                .setIntro(entity.getRemark())
                .setScopes(new ArrayList<>(splitScopes(entity.getScopes())))
                .setIsValid(Integer.valueOf(STATUS_ENABLED).equals(entity.getStatus()))
                .setExpiresTime(entity.getExpireTime() == null
                        ? SaTokenDao.NEVER_EXPIRE
                        : toEpochMilli(entity.getExpireTime()));
        if (entity.getCreateTime() != null) {
            model.setCreateTime(toEpochMilli(entity.getCreateTime()));
        }
        return model;
    }

    /**
     * 转换为脱敏列表视图
     *
     * @param entity 密钥实体
     * @return 脱敏视图
     */
    private ScribeApiKeyVO toVO(SysApiKey entity) {
        ScribeApiKeyVO vo = new ScribeApiKeyVO();
        fillVO(vo, entity);
        return vo;
    }

    /**
     * 填充基础脱敏字段
     *
     * @param vo     目标视图对象
     * @param entity 来源实体
     */
    private void fillVO(ScribeApiKeyVO vo, SysApiKey entity) {
        vo.setId(entity.getId() != null ? String.valueOf(entity.getId()) : null);
        vo.setName(entity.getName());
        vo.setKeyMask(entity.getKeyMask());
        vo.setScopes(splitScopes(entity.getScopes()));
        vo.setExpireTime(entity.getExpireTime());
        vo.setExpired(entity.getExpireTime() != null && entity.getExpireTime().isBefore(LocalDateTime.now()));
        vo.setStatus(entity.getStatus());
        vo.setRemark(entity.getRemark());
        vo.setCreateTime(entity.getCreateTime());
    }

    /**
     * 拆分逗号分隔的 Scope 字段
     *
     * @param scopes 原始字符串
     * @return Scope 列表
     */
    private static List<String> splitScopes(String scopes) {
        if (!StringUtils.hasText(scopes)) {
            return List.of();
        }
        return Arrays.stream(scopes.split(SCOPE_SEPARATOR))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    /**
     * LocalDateTime 转毫秒时间戳
     *
     * @param time 本地时间
     * @return 毫秒时间戳
     */
    private static long toEpochMilli(LocalDateTime time) {
        return time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
}
