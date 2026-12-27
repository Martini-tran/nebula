package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.nebula.common.ai.api.AiService;
import com.nebula.common.ai.properties.AiProperties;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.crypto.AesUtil;
import com.nebula.common.core.exception.BizException;
import com.nebula.common.oss.api.ObjectStorageService;
import com.nebula.common.security.apikey.ApiKeyMasker;
import com.nebula.scribe.ai.ScribeImageProperties;
import com.nebula.scribe.dto.ScribeAiSettingsSaveRequest;
import com.nebula.scribe.dto.ScribeAiSettingsTestRequest;
import com.nebula.scribe.entity.ScribeUserAiConfig;
import com.nebula.scribe.mapper.ScribeUserAiConfigMapper;
import com.nebula.scribe.service.ScribeUserAiConfigService;
import com.nebula.scribe.vo.ScribeAiSettingsVO;
import com.nebula.scribe.vo.ScribeAiTestResultVO;
import io.minio.BucketExistsArgs;
import io.minio.MinioClient;
import lombok.extern.slf4j.Slf4j;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.util.TimeValue;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 写作台作者级 BYOK AI 与对象存储配置服务实现
 * 1. 按作者用户隔离存储自定义文本大模型、AI 生图与对象存储参数，所有密钥经 {@link AesUtil} AES-GCM 加密入库
 * 2. 提供线程安全内存缓存（保存与重置时立即失效），供文本网关、生图网关与媒体存储服务零重启实时读取
 * 3. 内置文本对话探活、生图端点鉴权探活及七牛云 / S3 存储桶连通性测试能力
 *
 * @date: 2026-12-27 19:35:00
 * @author xiangqian
 */
@Slf4j
@Service
public class ScribeUserAiConfigServiceImpl implements ScribeUserAiConfigService {

    /**
     * 允许的对象存储模式白名单
     */
    private static final Set<String> ALLOWED_STORAGE_MODES = Set.of("system", "qiniu", "s3");

    /**
     * 七牛云常用区域编码到默认上传域名映射
     */
    public static final Map<String, String> QINIU_REGION_UPLOAD_HOSTS = Map.of(
            "z0", "https://up-z0.qiniup.com",
            "cn-east-2", "https://up-cn-east-2.qiniup.com",
            "z1", "https://up-z1.qiniup.com",
            "z2", "https://up-z2.qiniup.com",
            "na0", "https://up-na0.qiniup.com",
            "as0", "https://up-as0.qiniup.com"
    );

    /**
     * JSON 解析器
     */
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * 作者配置数据访问接口
     */
    private final ScribeUserAiConfigMapper configMapper;

    /**
     * 可选注入的公共 AI 服务（用于判断系统默认文本模型是否就绪）
     */
    private final ObjectProvider<AiService> aiServiceProvider;

    /**
     * 可选注入的公共 AI 属性（用于构造系统默认摘要）
     */
    private final ObjectProvider<AiProperties> aiPropertiesProvider;

    /**
     * 系统默认生图配置属性
     */
    private final ScribeImageProperties systemImageProperties;

    /**
     * 可选注入的系统默认对象存储服务
     */
    private final ObjectProvider<ObjectStorageService> systemStorageProvider;

    /**
     * 系统默认公开桶名称
     */
    private final String systemPublicBucket;

    /**
     * 与平台一致的 AES 加密密钥
     */
    private final String secret;

    /**
     * 连通性探测专用 HTTP 客户端
     */
    private final CloseableHttpClient httpClient;

    /**
     * 按用户ID缓存的配置行（Optional.empty() 表示该作者尚未创建自定义记录）
     */
    private final Map<Long, Optional<ScribeUserAiConfig>> cache = new ConcurrentHashMap<>();

    /**
     * 构造作者级配置服务（Spring 注入入口）
     *
     * @param configMapper          配置 Mapper
     * @param aiServiceProvider     系统默认 AI 服务提供者
     * @param aiPropertiesProvider  系统默认 AI 配置提供者
     * @param systemImageProperties 系统默认生图配置
     * @param systemStorageProvider 系统默认对象存储提供者
     * @param systemPublicBucket    系统默认公开桶名
     * @param secret                AES 加密密钥
     */
    @Autowired
    public ScribeUserAiConfigServiceImpl(
            ScribeUserAiConfigMapper configMapper,
            ObjectProvider<AiService> aiServiceProvider,
            ObjectProvider<AiProperties> aiPropertiesProvider,
            ScribeImageProperties systemImageProperties,
            ObjectProvider<ObjectStorageService> systemStorageProvider,
            @Value("${nebula.scribe.media.public-bucket:public}") String systemPublicBucket,
            @Value("${nebula.security.api-key.secret:nebula-ai-profile-default-secret}") String secret) {
        this.configMapper = configMapper;
        this.aiServiceProvider = aiServiceProvider;
        this.aiPropertiesProvider = aiPropertiesProvider;
        this.systemImageProperties = systemImageProperties != null ? systemImageProperties : new ScribeImageProperties();
        this.systemStorageProvider = systemStorageProvider;
        this.systemPublicBucket = StringUtils.hasText(systemPublicBucket) ? systemPublicBucket.trim() : "public";
        this.secret = StringUtils.hasText(secret) ? secret.trim() : "nebula-ai-profile-default-secret";
        this.httpClient = HttpClients.custom()
                .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                        .setDefaultConnectionConfig(ConnectionConfig.custom()
                                .setConnectTimeout(Timeout.ofSeconds(10))
                                .setSocketTimeout(Timeout.ofSeconds(30))
                                .setValidateAfterInactivity(TimeValue.ofSeconds(5))
                                .build())
                        .build())
                .evictExpiredConnections()
                .evictIdleConnections(TimeValue.ofSeconds(20))
                .build();
    }

    /**
     * 查询当前登录作者的 AI 与对象存储配置
     *
     * @return 脱敏配置视图
     */
    @Override
    public ScribeAiSettingsVO getMine() {
        Long userId = requireUserId();
        ScribeUserAiConfig entity = loadEntity(userId);
        return toVO(entity);
    }

    /**
     * 保存或更新当前登录作者的配置（密钥留空时保留原密文）
     *
     * @param req 保存请求
     * @return 更新后的脱敏配置视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ScribeAiSettingsVO saveMine(ScribeAiSettingsSaveRequest req) {
        if (req == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "配置参数不能为空");
        }
        Long userId = requireUserId();
        ScribeUserAiConfig existing = queryEntityFromDb(userId);
        boolean isNew = existing == null;
        ScribeUserAiConfig entity = isNew ? new ScribeUserAiConfig() : existing;
        if (isNew) {
            entity.setUserId(userId);
            entity.setLlmEnabled(0);
            entity.setImageEnabled(0);
            entity.setStorageMode("system");
        }

        // 1. 文本大模型字段
        if (req.getLlmEnabled() != null) {
            entity.setLlmEnabled(Boolean.TRUE.equals(req.getLlmEnabled()) ? 1 : 0);
        }
        if (req.getLlmProvider() != null) {
            entity.setLlmProvider(trimToNull(req.getLlmProvider()));
        }
        if (req.getLlmBaseUrl() != null) {
            String url = trimToNull(req.getLlmBaseUrl());
            if (url != null) {
                validateHttpUrl(url, "文本模型 API 地址");
            }
            entity.setLlmBaseUrl(url);
        }
        if (Boolean.TRUE.equals(req.getClearLlmApiKey())) {
            entity.setLlmApiKeyEnc(null);
            entity.setLlmApiKeyMask(null);
        } else if (StringUtils.hasText(req.getLlmApiKey())) {
            String raw = req.getLlmApiKey().trim();
            entity.setLlmApiKeyEnc(AesUtil.encrypt(raw, secret));
            entity.setLlmApiKeyMask(ApiKeyMasker.mask(raw));
        }
        if (req.getLlmModel() != null) {
            entity.setLlmModel(trimToNull(req.getLlmModel()));
        }
        if (req.getLlmTemperature() != null) {
            entity.setLlmTemperature(req.getLlmTemperature());
        }
        if (req.getLlmMaxTokens() != null) {
            entity.setLlmMaxTokens(req.getLlmMaxTokens());
        }
        if (req.getLlmTimeoutMs() != null) {
            entity.setLlmTimeoutMs(req.getLlmTimeoutMs());
        }

        // 2. AI 生图引擎字段
        if (req.getImageEnabled() != null) {
            entity.setImageEnabled(Boolean.TRUE.equals(req.getImageEnabled()) ? 1 : 0);
        }
        if (req.getImageProvider() != null) {
            entity.setImageProvider(trimToNull(req.getImageProvider()));
        }
        if (req.getImageBaseUrl() != null) {
            String url = trimToNull(req.getImageBaseUrl());
            if (url != null) {
                validateHttpUrl(url, "AI 生图 API 地址");
            }
            entity.setImageBaseUrl(url);
        }
        if (Boolean.TRUE.equals(req.getClearImageApiKey())) {
            entity.setImageApiKeyEnc(null);
            entity.setImageApiKeyMask(null);
        } else if (StringUtils.hasText(req.getImageApiKey())) {
            String raw = req.getImageApiKey().trim();
            entity.setImageApiKeyEnc(AesUtil.encrypt(raw, secret));
            entity.setImageApiKeyMask(ApiKeyMasker.mask(raw));
        }
        if (req.getImageModel() != null) {
            entity.setImageModel(trimToNull(req.getImageModel()));
        }
        if (req.getImageDefaultSize() != null) {
            entity.setImageDefaultSize(trimToNull(req.getImageDefaultSize()));
        }
        if (req.getImageTimeoutMs() != null) {
            entity.setImageTimeoutMs(req.getImageTimeoutMs());
        }

        // 3. 对象存储字段
        if (req.getStorageMode() != null) {
            String mode = req.getStorageMode().trim().toLowerCase(Locale.ROOT);
            if (!ALLOWED_STORAGE_MODES.contains(mode)) {
                throw new BizException(HttpStatus.BAD_REQUEST, "对象存储模式仅支持 system、qiniu 或 s3");
            }
            entity.setStorageMode(mode);
        }
        if (req.getStorageEndpoint() != null) {
            String ep = trimToNull(req.getStorageEndpoint());
            if (ep != null) {
                validateHttpUrl(ep, "对象存储端点地址");
            }
            entity.setStorageEndpoint(ep);
        }
        if (req.getStorageRegion() != null) {
            entity.setStorageRegion(trimToNull(req.getStorageRegion()));
        }
        if (req.getStorageBucket() != null) {
            entity.setStorageBucket(trimToNull(req.getStorageBucket()));
        }
        if (Boolean.TRUE.equals(req.getClearStorageAccessKey())) {
            entity.setStorageAccessKeyEnc(null);
            entity.setStorageAccessKeyMask(null);
        } else if (StringUtils.hasText(req.getStorageAccessKey())) {
            String raw = req.getStorageAccessKey().trim();
            entity.setStorageAccessKeyEnc(AesUtil.encrypt(raw, secret));
            entity.setStorageAccessKeyMask(ApiKeyMasker.mask(raw));
        }
        if (Boolean.TRUE.equals(req.getClearStorageSecretKey())) {
            entity.setStorageSecretKeyEnc(null);
            entity.setStorageSecretKeyMask(null);
        } else if (StringUtils.hasText(req.getStorageSecretKey())) {
            String raw = req.getStorageSecretKey().trim();
            entity.setStorageSecretKeyEnc(AesUtil.encrypt(raw, secret));
            entity.setStorageSecretKeyMask(ApiKeyMasker.mask(raw));
        }
        if (req.getStoragePublicDomain() != null) {
            String domain = trimToNull(req.getStoragePublicDomain());
            if (domain != null) {
                validateHttpUrl(domain, "对象存储公开访问域名");
            }
            entity.setStoragePublicDomain(domain);
        }
        if (req.getStoragePathPrefix() != null) {
            entity.setStoragePathPrefix(trimToNull(req.getStoragePathPrefix()));
        }

        // 开启自定义时的基础完整性校验
        validateEnabledSections(entity);

        if (isNew) {
            configMapper.insert(entity);
        } else {
            configMapper.updateById(entity);
        }
        cache.remove(userId);
        ScribeUserAiConfig reloaded = loadEntity(userId);
        log.info("作者保存写作台 AI 与对象存储配置成功, userId={}, llmEnabled={}, imageEnabled={}, storageMode={}",
                userId, entity.getLlmEnabled(), entity.getImageEnabled(), entity.getStorageMode());
        return toVO(reloaded);
    }

    /**
     * 重置作者指定分区配置并恢复系统默认
     *
     * @param section all / llm / image / storage
     * @return 重置后的配置视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ScribeAiSettingsVO resetMine(String section) {
        Long userId = requireUserId();
        String scope = StringUtils.hasText(section) ? section.trim().toLowerCase(Locale.ROOT) : "all";
        ScribeUserAiConfig existing = queryEntityFromDb(userId);
        if (existing == null) {
            cache.remove(userId);
            return toVO(null);
        }
        if ("all".equals(scope) || "llm".equals(scope)) {
            existing.setLlmEnabled(0);
            existing.setLlmProvider(null);
            existing.setLlmBaseUrl(null);
            existing.setLlmApiKeyEnc(null);
            existing.setLlmApiKeyMask(null);
            existing.setLlmModel(null);
            existing.setLlmTemperature(null);
            existing.setLlmMaxTokens(null);
            existing.setLlmTimeoutMs(null);
        }
        if ("all".equals(scope) || "image".equals(scope)) {
            existing.setImageEnabled(0);
            existing.setImageProvider(null);
            existing.setImageBaseUrl(null);
            existing.setImageApiKeyEnc(null);
            existing.setImageApiKeyMask(null);
            existing.setImageModel(null);
            existing.setImageDefaultSize(null);
            existing.setImageTimeoutMs(null);
        }
        if ("all".equals(scope) || "storage".equals(scope)) {
            existing.setStorageMode("system");
            existing.setStorageEndpoint(null);
            existing.setStorageRegion(null);
            existing.setStorageBucket(null);
            existing.setStorageAccessKeyEnc(null);
            existing.setStorageAccessKeyMask(null);
            existing.setStorageSecretKeyEnc(null);
            existing.setStorageSecretKeyMask(null);
            existing.setStoragePublicDomain(null);
            existing.setStoragePathPrefix(null);
        }
        configMapper.updateById(existing);
        cache.remove(userId);
        log.info("作者重置写作台配置并恢复系统默认, userId={}, section={}", userId, scope);
        return toVO(loadEntity(userId));
    }

    /**
     * 实时测试文本大模型、AI 生图或对象存储的连通性
     *
     * @param req 测试请求
     * @return 测试结果视图
     */
    @Override
    public ScribeAiTestResultVO testConnection(ScribeAiSettingsTestRequest req) {
        if (req == null || !StringUtils.hasText(req.getTarget())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请指定测试目标（llm / image / storage）");
        }
        Long userId = requireUserId();
        ScribeUserAiConfig saved = loadEntity(userId);
        String target = req.getTarget().trim().toLowerCase(Locale.ROOT);
        return switch (target) {
            case "llm" -> testLlm(req, saved);
            case "image" -> testImage(req, saved);
            case "storage" -> testStorage(req, saved);
            default -> throw new BizException(HttpStatus.BAD_REQUEST, "不支持的测试目标: " + target);
        };
    }

    /**
     * 解析作者自定义文本大模型运行时配置（未启用或缺少必要参数时返回 null）
     *
     * @param userId 作者用户ID
     * @return 运行时配置或 null
     */
    @Override
    public ResolvedLlmConfig resolveCustomLlm(Long userId) {
        if (userId == null) {
            return null;
        }
        ScribeUserAiConfig entity = loadEntity(userId);
        if (entity == null || !Integer.valueOf(1).equals(entity.getLlmEnabled())) {
            return null;
        }
        String apiKey = decryptSafely(entity.getLlmApiKeyEnc());
        if (!StringUtils.hasText(entity.getLlmBaseUrl()) || !StringUtils.hasText(apiKey) || !StringUtils.hasText(entity.getLlmModel())) {
            return null;
        }
        return new ResolvedLlmConfig(
                StringUtils.hasText(entity.getLlmProvider()) ? entity.getLlmProvider() : "openai",
                entity.getLlmBaseUrl(),
                apiKey,
                entity.getLlmModel(),
                entity.getLlmTemperature() != null ? entity.getLlmTemperature() : 0.7d,
                entity.getLlmMaxTokens() != null ? entity.getLlmMaxTokens() : 4096,
                entity.getLlmTimeoutMs() != null ? entity.getLlmTimeoutMs() : 120000
        );
    }

    /**
     * 解析作者自定义 AI 生图运行时配置（未启用或缺少必要参数时返回 null）
     *
     * @param userId 作者用户ID
     * @return 运行时配置或 null
     */
    @Override
    public ResolvedImageConfig resolveCustomImage(Long userId) {
        if (userId == null) {
            return null;
        }
        ScribeUserAiConfig entity = loadEntity(userId);
        if (entity == null || !Integer.valueOf(1).equals(entity.getImageEnabled())) {
            return null;
        }
        String apiKey = decryptSafely(entity.getImageApiKeyEnc());
        if (!StringUtils.hasText(entity.getImageBaseUrl()) || !StringUtils.hasText(apiKey)) {
            return null;
        }
        return new ResolvedImageConfig(
                StringUtils.hasText(entity.getImageProvider()) ? entity.getImageProvider() : "rova",
                entity.getImageBaseUrl(),
                apiKey,
                trimToNull(entity.getImageModel()),
                StringUtils.hasText(entity.getImageDefaultSize()) ? entity.getImageDefaultSize() : "1024x1792",
                entity.getImageTimeoutMs() != null ? entity.getImageTimeoutMs() : 240000
        );
    }

    /**
     * 解析作者自定义对象存储运行时配置（系统模式或缺少必要参数时返回 null）
     *
     * @param userId 作者用户ID
     * @return 运行时配置或 null
     */
    @Override
    public ResolvedStorageConfig resolveCustomStorage(Long userId) {
        if (userId == null) {
            return null;
        }
        ScribeUserAiConfig entity = loadEntity(userId);
        if (entity == null || !StringUtils.hasText(entity.getStorageMode()) || "system".equalsIgnoreCase(entity.getStorageMode())) {
            return null;
        }
        String ak = decryptSafely(entity.getStorageAccessKeyEnc());
        String sk = decryptSafely(entity.getStorageSecretKeyEnc());
        if (!StringUtils.hasText(entity.getStorageBucket()) || !StringUtils.hasText(ak) || !StringUtils.hasText(sk)) {
            return null;
        }
        return new ResolvedStorageConfig(
                entity.getStorageMode().toLowerCase(Locale.ROOT),
                trimToNull(entity.getStorageEndpoint()),
                trimToNull(entity.getStorageRegion()),
                entity.getStorageBucket().trim(),
                ak,
                sk,
                trimToNull(entity.getStoragePublicDomain()),
                StringUtils.hasText(entity.getStoragePathPrefix()) ? entity.getStoragePathPrefix().trim() : "scribe"
        );
    }

    /**
     * 执行文本大模型最小对话探活
     *
     * @param req   测试请求
     * @param saved 已保存配置
     * @return 测试结果
     */
    private ScribeAiTestResultVO testLlm(ScribeAiSettingsTestRequest req, ScribeUserAiConfig saved) {
        long start = System.currentTimeMillis();
        String baseUrl = firstText(req.getLlmBaseUrl(), saved != null ? saved.getLlmBaseUrl() : null, systemLlmBaseUrl());
        String model = firstText(req.getLlmModel(), saved != null ? saved.getLlmModel() : null, systemLlmModel());
        String apiKey = firstText(req.getLlmApiKey(), saved != null ? decryptSafely(saved.getLlmApiKeyEnc()) : null, systemLlmApiKey());
        if (!StringUtils.hasText(baseUrl) || !StringUtils.hasText(apiKey) || !StringUtils.hasText(model)) {
            return testResult("llm", false, start, "缺少文本模型地址、模型名称或 API Key", null);
        }
        validateHttpUrl(baseUrl, "文本模型 API 地址");

        String endpoint = trimTrailingSlash(baseUrl) + "/chat/completions";
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", model);
        payload.put("max_tokens", 16);
        payload.put("temperature", 0);
        payload.put("messages", List.of(Map.of("role", "user", "content", "Reply with OK only.")));

        HttpPost post = new HttpPost(endpoint);
        post.setConfig(RequestConfig.custom()
                .setResponseTimeout(Timeout.ofSeconds(30))
                .setConnectionRequestTimeout(Timeout.ofSeconds(10))
                .build());
        post.setHeader("Authorization", "Bearer " + apiKey);
        post.setHeader("Content-Type", "application/json");
        try {
            post.setEntity(new StringEntity(JSON.writeValueAsString(payload), ContentType.APPLICATION_JSON));
            return httpClient.execute(post, response -> {
                int code = response.getCode();
                String body = readText(response.getEntity());
                if (code >= 200 && code < 300) {
                    String reply = extractChatReply(body);
                    return testResult("llm", true, start,
                            "文本大模型连通成功（HTTP " + code + "）",
                            "模型 " + model + (StringUtils.hasText(reply) ? " 返回：" + brief(reply, 80) : ""));
                }
                return testResult("llm", false, start,
                        "文本大模型调用失败（HTTP " + code + "）", brief(body, 220));
            });
        } catch (Exception e) {
            return testResult("llm", false, start, "文本大模型连接异常", brief(e.getMessage(), 200));
        }
    }

    /**
     * 执行 AI 生图服务鉴权与端点可达性探测（调用 /models 探测，不消耗生图额度）
     *
     * @param req   测试请求
     * @param saved 已保存配置
     * @return 测试结果
     */
    private ScribeAiTestResultVO testImage(ScribeAiSettingsTestRequest req, ScribeUserAiConfig saved) {
        long start = System.currentTimeMillis();
        String baseUrl = firstText(req.getImageBaseUrl(), saved != null ? saved.getImageBaseUrl() : null, systemImageProperties.getBaseUrl());
        String apiKey = firstText(req.getImageApiKey(), saved != null ? decryptSafely(saved.getImageApiKeyEnc()) : null, systemImageProperties.getApiKey());
        if (!StringUtils.hasText(baseUrl) || !StringUtils.hasText(apiKey)) {
            return testResult("image", false, start, "缺少生图 API 地址或 API Key", null);
        }
        validateHttpUrl(baseUrl, "AI 生图 API 地址");

        String modelsEndpoint = trimTrailingSlash(baseUrl) + "/models";
        HttpGet get = new HttpGet(modelsEndpoint);
        get.setConfig(RequestConfig.custom()
                .setResponseTimeout(Timeout.ofSeconds(15))
                .setConnectionRequestTimeout(Timeout.ofSeconds(10))
                .build());
        get.setHeader("Authorization", "Bearer " + apiKey);
        try {
            return httpClient.execute(get, response -> {
                int code = response.getCode();
                String body = readText(response.getEntity());
                if (code >= 200 && code < 300) {
                    return testResult("image", true, start,
                            "AI 生图服务连通且鉴权通过（HTTP " + code + "）",
                            "端点：" + trimTrailingSlash(baseUrl));
                }
                if (code == 401 || code == 403) {
                    return testResult("image", false, start,
                            "AI 生图密钥鉴权失败（HTTP " + code + "）", brief(body, 200));
                }
                if (code == 404 || code == 405) {
                    // 部分生图网关仅暴露 /images/generations，不提供 /models，但已确认主机与 TLS 可达
                    return testResult("image", true, start,
                            "生图服务主机可达（上游未开放 /models 列表接口，HTTP " + code + "）",
                            "端点：" + trimTrailingSlash(baseUrl) + "；实际生图将请求 /images/generations 与 /images/edits");
                }
                return testResult("image", false, start,
                        "AI 生图服务返回异常状态（HTTP " + code + "）", brief(body, 200));
            });
        } catch (Exception e) {
            return testResult("image", false, start, "AI 生图服务连接异常", brief(e.getMessage(), 200));
        }
    }

    /**
     * 执行对象存储连通性测试（支持系统默认 MinIO、七牛云 Kodo 与通用 S3）
     *
     * @param req   测试请求
     * @param saved 已保存配置
     * @return 测试结果
     */
    private ScribeAiTestResultVO testStorage(ScribeAiSettingsTestRequest req, ScribeUserAiConfig saved) {
        long start = System.currentTimeMillis();
        String mode = firstText(req.getStorageMode(), saved != null ? saved.getStorageMode() : null, "system")
                .toLowerCase(Locale.ROOT);
        if ("system".equals(mode)) {
            boolean ready = systemStorageProvider.getIfAvailable() != null;
            return testResult("storage", ready, start,
                    ready ? "系统默认 MinIO 对象存储已就绪" : "当前本地节点未启用系统 MinIO（小图将自动降级 DataURI）",
                    "默认桶：" + systemPublicBucket);
        }

        String bucket = firstText(req.getStorageBucket(), saved != null ? saved.getStorageBucket() : null, null);
        String ak = firstText(req.getStorageAccessKey(), saved != null ? decryptSafely(saved.getStorageAccessKeyEnc()) : null, null);
        String sk = firstText(req.getStorageSecretKey(), saved != null ? decryptSafely(saved.getStorageSecretKeyEnc()) : null, null);
        String endpoint = firstText(req.getStorageEndpoint(), saved != null ? saved.getStorageEndpoint() : null, null);
        String region = firstText(req.getStorageRegion(), saved != null ? saved.getStorageRegion() : null, "z0");
        String publicDomain = firstText(req.getStoragePublicDomain(), saved != null ? saved.getStoragePublicDomain() : null, null);

        if (!StringUtils.hasText(bucket) || !StringUtils.hasText(ak) || !StringUtils.hasText(sk)) {
            return testResult("storage", false, start, "请补齐存储桶（Bucket）、AccessKey 与 SecretKey", null);
        }

        if ("qiniu".equals(mode)) {
            String uploadHost = StringUtils.hasText(endpoint)
                    ? trimTrailingSlash(endpoint)
                    : QINIU_REGION_UPLOAD_HOSTS.getOrDefault(region, "https://up-z0.qiniup.com");
            validateHttpUrl(uploadHost, "七牛云上传端点");
            if (!StringUtils.hasText(publicDomain)) {
                return testResult("storage", false, start, "七牛云模式必须填写公开访问域名（测试域名或已绑定加速域名）", null);
            }
            validateHttpUrl(publicDomain, "七牛云公开访问域名");
            try {
                HttpGet probe = new HttpGet(uploadHost);
                probe.setConfig(RequestConfig.custom().setResponseTimeout(Timeout.ofSeconds(10)).build());
                return httpClient.execute(probe, resp -> {
                    int code = resp.getCode();
                    EntityUtils.consumeQuietly(resp.getEntity());
                    return testResult("storage", true, start,
                            "七牛云上传端点连通成功（HTTP " + code + "）",
                            "上传节点：" + uploadHost + "，目标桶：" + bucket + "，外链域：" + trimTrailingSlash(publicDomain));
                });
            } catch (Exception e) {
                return testResult("storage", false, start, "七牛云上传节点连接失败", brief(e.getMessage(), 200));
            }
        }

        if ("s3".equals(mode)) {
            if (!StringUtils.hasText(endpoint)) {
                return testResult("storage", false, start, "S3 兼容模式必须填写 Endpoint 地址", null);
            }
            validateHttpUrl(endpoint, "S3 Endpoint");
            try {
                MinioClient.Builder builder = MinioClient.builder()
                        .endpoint(trimTrailingSlash(endpoint))
                        .credentials(ak, sk);
                if (StringUtils.hasText(region)) {
                    builder.region(region);
                }
                MinioClient client = builder.build();
                client.setTimeout(10000, 15000, 15000);
                boolean exists = client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build());
                if (exists) {
                    return testResult("storage", true, start,
                            "S3 存储桶校验通过，可正常写入",
                            "Endpoint：" + trimTrailingSlash(endpoint) + "，Bucket：" + bucket);
                }
                return testResult("storage", false, start,
                        "S3 服务连通，但未找到存储桶：" + bucket,
                        "请检查 Bucket 名称或账号权限");
            } catch (Exception e) {
                return testResult("storage", false, start, "S3 连通性校验失败", brief(e.getMessage(), 220));
            }
        }

        return testResult("storage", false, start, "不支持的存储模式: " + mode, null);
    }

    /**
     * 校验已启用模块的必填项完整性
     *
     * @param entity 待保存实体
     */
    private void validateEnabledSections(ScribeUserAiConfig entity) {
        if (Integer.valueOf(1).equals(entity.getLlmEnabled())) {
            if (!StringUtils.hasText(entity.getLlmBaseUrl())
                    || !StringUtils.hasText(entity.getLlmModel())
                    || !StringUtils.hasText(entity.getLlmApiKeyEnc())) {
                throw new BizException(HttpStatus.BAD_REQUEST,
                        "启用自定义文本大模型时，必须填写 API 地址、模型名称与 API Key");
            }
        }
        if (Integer.valueOf(1).equals(entity.getImageEnabled())) {
            if (!StringUtils.hasText(entity.getImageBaseUrl())
                    || !StringUtils.hasText(entity.getImageApiKeyEnc())) {
                throw new BizException(HttpStatus.BAD_REQUEST,
                        "启用自定义 AI 生图引擎时，必须填写生图 API 地址与 API Key");
            }
        }
        if ("qiniu".equalsIgnoreCase(entity.getStorageMode())) {
            if (!StringUtils.hasText(entity.getStorageBucket())
                    || !StringUtils.hasText(entity.getStorageAccessKeyEnc())
                    || !StringUtils.hasText(entity.getStorageSecretKeyEnc())
                    || !StringUtils.hasText(entity.getStoragePublicDomain())) {
                throw new BizException(HttpStatus.BAD_REQUEST,
                        "启用七牛云对象存储时，必须填写 Bucket、AccessKey、SecretKey 与公开访问域名");
            }
        } else if ("s3".equalsIgnoreCase(entity.getStorageMode())) {
            if (!StringUtils.hasText(entity.getStorageEndpoint())
                    || !StringUtils.hasText(entity.getStorageBucket())
                    || !StringUtils.hasText(entity.getStorageAccessKeyEnc())
                    || !StringUtils.hasText(entity.getStorageSecretKeyEnc())) {
                throw new BizException(HttpStatus.BAD_REQUEST,
                        "启用 S3 兼容存储时，必须填写 Endpoint、Bucket、AccessKey 与 SecretKey");
            }
        }
    }

    /**
     * 构造返回前端的脱敏配置视图
     *
     * @param entity 数据库配置行（可为 null）
     * @return 配置视图
     */
    private ScribeAiSettingsVO toVO(ScribeUserAiConfig entity) {
        ScribeAiSettingsVO.SystemDefaultsVO defaults = buildSystemDefaults();
        ScribeAiSettingsVO vo = new ScribeAiSettingsVO();
        vo.setSystemDefaults(defaults);

        if (entity != null) {
            vo.setLlmEnabled(Integer.valueOf(1).equals(entity.getLlmEnabled()));
            vo.setLlmProvider(firstText(entity.getLlmProvider(), null, "openai"));
            vo.setLlmBaseUrl(entity.getLlmBaseUrl());
            vo.setLlmHasApiKey(StringUtils.hasText(entity.getLlmApiKeyEnc()));
            vo.setLlmApiKeyMask(entity.getLlmApiKeyMask());
            vo.setLlmModel(entity.getLlmModel());
            vo.setLlmTemperature(entity.getLlmTemperature() != null ? entity.getLlmTemperature() : 0.7d);
            vo.setLlmMaxTokens(entity.getLlmMaxTokens() != null ? entity.getLlmMaxTokens() : 4096);
            vo.setLlmTimeoutMs(entity.getLlmTimeoutMs() != null ? entity.getLlmTimeoutMs() : 120000);

            vo.setImageEnabled(Integer.valueOf(1).equals(entity.getImageEnabled()));
            vo.setImageProvider(firstText(entity.getImageProvider(), null, "rova"));
            vo.setImageBaseUrl(entity.getImageBaseUrl());
            vo.setImageHasApiKey(StringUtils.hasText(entity.getImageApiKeyEnc()));
            vo.setImageApiKeyMask(entity.getImageApiKeyMask());
            vo.setImageModel(entity.getImageModel());
            vo.setImageDefaultSize(firstText(entity.getImageDefaultSize(), null, "1024x1792"));
            vo.setImageTimeoutMs(entity.getImageTimeoutMs() != null ? entity.getImageTimeoutMs() : 240000);

            vo.setStorageMode(firstText(entity.getStorageMode(), null, "system"));
            vo.setStorageEndpoint(entity.getStorageEndpoint());
            vo.setStorageRegion(firstText(entity.getStorageRegion(), null, "z0"));
            vo.setStorageBucket(entity.getStorageBucket());
            vo.setStorageHasAccessKey(StringUtils.hasText(entity.getStorageAccessKeyEnc()));
            vo.setStorageAccessKeyMask(entity.getStorageAccessKeyMask());
            vo.setStorageHasSecretKey(StringUtils.hasText(entity.getStorageSecretKeyEnc()));
            vo.setStorageSecretKeyMask(entity.getStorageSecretKeyMask());
            vo.setStoragePublicDomain(entity.getStoragePublicDomain());
            vo.setStoragePathPrefix(firstText(entity.getStoragePathPrefix(), null, "scribe"));
            vo.setUpdateTime(entity.getUpdateTime());
        } else {
            vo.setLlmEnabled(false);
            vo.setLlmProvider("openai");
            vo.setLlmTemperature(0.7d);
            vo.setLlmMaxTokens(4096);
            vo.setLlmTimeoutMs(120000);
            vo.setImageEnabled(false);
            vo.setImageProvider("rova");
            vo.setImageDefaultSize("1024x1792");
            vo.setImageTimeoutMs(240000);
            vo.setStorageMode("system");
            vo.setStorageRegion("z0");
            vo.setStoragePathPrefix("scribe");
        }

        boolean customLlmReady = vo.isLlmEnabled() && vo.isLlmHasApiKey()
                && StringUtils.hasText(vo.getLlmBaseUrl()) && StringUtils.hasText(vo.getLlmModel());
        vo.setLlmEffectiveSource(customLlmReady ? "custom" : (defaults.isLlmAvailable() ? "system" : "none"));

        boolean customImgReady = vo.isImageEnabled() && vo.isImageHasApiKey()
                && StringUtils.hasText(vo.getImageBaseUrl());
        vo.setImageEffectiveSource(customImgReady ? "custom" : (defaults.isImageAvailable() ? "system" : "none"));

        if ("qiniu".equals(vo.getStorageMode()) && vo.isStorageHasAccessKey() && vo.isStorageHasSecretKey()
                && StringUtils.hasText(vo.getStorageBucket()) && StringUtils.hasText(vo.getStoragePublicDomain())) {
            vo.setStorageEffectiveSource("qiniu");
        } else if ("s3".equals(vo.getStorageMode()) && vo.isStorageHasAccessKey() && vo.isStorageHasSecretKey()
                && StringUtils.hasText(vo.getStorageBucket()) && StringUtils.hasText(vo.getStorageEndpoint())) {
            vo.setStorageEffectiveSource("s3");
        } else {
            vo.setStorageEffectiveSource(defaults.isStorageAvailable() ? "system" : "inline");
        }
        return vo;
    }

    /**
     * 汇总系统默认配置脱敏摘要
     *
     * @return 系统默认摘要视图
     */
    private ScribeAiSettingsVO.SystemDefaultsVO buildSystemDefaults() {
        ScribeAiSettingsVO.SystemDefaultsVO d = new ScribeAiSettingsVO.SystemDefaultsVO();
        AiProperties aiProps = aiPropertiesProvider.getIfAvailable();
        boolean llmReady = aiServiceProvider.getIfAvailable() != null
                && (aiProps == null || aiProps.getOpenai() == null || StringUtils.hasText(aiProps.getOpenai().getApiKey()));
        d.setLlmAvailable(llmReady);
        d.setLlmProvider(aiProps != null ? aiProps.getProvider() : null);
        d.setLlmBaseUrl(systemLlmBaseUrl());
        d.setLlmModel(systemLlmModel());

        boolean imgReady = systemImageProperties.isEnabled()
                && StringUtils.hasText(systemImageProperties.getBaseUrl())
                && StringUtils.hasText(systemImageProperties.getApiKey());
        d.setImageAvailable(imgReady);
        d.setImageProvider(systemImageProperties.getProvider());
        d.setImageBaseUrl(systemImageProperties.getBaseUrl());
        d.setImageDefaultSize(systemImageProperties.getDefaultSize());

        d.setStorageAvailable(systemStorageProvider.getIfAvailable() != null);
        d.setStorageBucket(systemPublicBucket);
        return d;
    }

    /**
     * 读取作者配置（优先命中内存缓存）
     *
     * @param userId 作者用户ID
     * @return 配置实体或 null
     */
    private ScribeUserAiConfig loadEntity(Long userId) {
        return cache.computeIfAbsent(userId, id -> Optional.ofNullable(queryEntityFromDb(id))).orElse(null);
    }

    /**
     * 直接查询数据库中的作者配置行
     *
     * @param userId 作者用户ID
     * @return 配置实体或 null
     */
    private ScribeUserAiConfig queryEntityFromDb(Long userId) {
        return configMapper.selectOne(
                new LambdaQueryWrapper<ScribeUserAiConfig>()
                        .eq(ScribeUserAiConfig::getUserId, userId)
                        .last("LIMIT 1"));
    }

    /**
     * 安全解密 AES-GCM 密文
     *
     * @param cipher 密文串
     * @return 明文或 null
     */
    private String decryptSafely(String cipher) {
        if (!StringUtils.hasText(cipher)) {
            return null;
        }
        try {
            return AesUtil.decrypt(cipher, secret);
        } catch (Exception e) {
            log.warn("解密写作台作者配置密钥失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 校验 HTTP/HTTPS 地址格式
     *
     * @param url   待校验地址
     * @param label 字段中文名
     */
    private static void validateHttpUrl(String url, String label) {
        String lower = url.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            throw new BizException(HttpStatus.BAD_REQUEST, label + "必须以 http:// 或 https:// 开头");
        }
    }

    /**
     * 获取当前登录用户ID
     *
     * @return 用户ID
     */
    private static Long requireUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BizException(HttpStatus.UNAUTHORIZED, "请先登录后再管理写作台配置");
        }
        return userId;
    }

    /**
     * 提取系统默认文本模型 BaseUrl
     *
     * @return BaseUrl 或 null
     */
    private String systemLlmBaseUrl() {
        AiProperties props = aiPropertiesProvider.getIfAvailable();
        return props != null && props.getOpenai() != null ? props.getOpenai().getBaseUrl() : null;
    }

    /**
     * 提取系统默认文本模型名称
     *
     * @return 模型名或 null
     */
    private String systemLlmModel() {
        AiProperties props = aiPropertiesProvider.getIfAvailable();
        return props != null && props.getOpenai() != null ? props.getOpenai().getModel() : null;
    }

    /**
     * 提取系统默认文本模型 API Key
     *
     * @return API Key 或 null
     */
    private String systemLlmApiKey() {
        AiProperties props = aiPropertiesProvider.getIfAvailable();
        return props != null && props.getOpenai() != null ? props.getOpenai().getApiKey() : null;
    }

    /**
     * 组装连通性测试结果对象
     *
     * @param target  目标模块
     * @param ok      是否成功
     * @param startMs 开始时间戳
     * @param message 结论文案
     * @param detail  补充详情
     * @return 结果视图
     */
    private static ScribeAiTestResultVO testResult(String target, boolean ok, long startMs, String message, String detail) {
        ScribeAiTestResultVO vo = new ScribeAiTestResultVO();
        vo.setTarget(target);
        vo.setOk(ok);
        vo.setLatencyMs(Math.max(1L, System.currentTimeMillis() - startMs));
        vo.setMessage(message);
        vo.setDetail(detail);
        return vo;
    }

    /**
     * 从 OpenAI 兼容响应中提取首条回复文本
     *
     * @param body 响应 JSON 文本
     * @return 回复内容或 null
     */
    private static String extractChatReply(String body) {
        if (!StringUtils.hasText(body)) {
            return null;
        }
        try {
            JsonNode root = JSON.readTree(body);
            JsonNode msg = root.path("choices").path(0).path("message").path("content");
            return msg.isMissingNode() || msg.isNull() ? null : msg.asString();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 读取 HTTP 响应体文本
     *
     * @param entity 响应实体
     * @return UTF-8 文本
     */
    private static String readText(HttpEntity entity) {
        if (entity == null) {
            return "";
        }
        try {
            return EntityUtils.toString(entity, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * 返回第一个非空文本
     *
     * @param a 候选 1
     * @param b 候选 2
     * @param c 候选 3
     * @return 非空字符串或 null
     */
    private static String firstText(String a, String b, String c) {
        if (StringUtils.hasText(a)) {
            return a.trim();
        }
        if (StringUtils.hasText(b)) {
            return b.trim();
        }
        return StringUtils.hasText(c) ? c.trim() : null;
    }

    /**
     * 去除字符串首尾空格，空白返回 null
     *
     * @param raw 原文本
     * @return 处理后文本或 null
     */
    private static String trimToNull(String raw) {
        return StringUtils.hasText(raw) ? raw.trim() : null;
    }

    /**
     * 去除末尾多余斜杠
     *
     * @param url 原始地址
     * @return 规范化地址
     */
    private static String trimTrailingSlash(String url) {
        String res = url.trim();
        while (res.endsWith("/")) {
            res = res.substring(0, res.length() - 1);
        }
        return res;
    }

    /**
     * 截断过长提示文本
     *
     * @param text 原文
     * @param max  最大长度
     * @return 截断后文本
     */
    private static String brief(String text, int max) {
        if (text == null) {
            return "";
        }
        String clean = text.replace('\r', ' ').replace('\n', ' ').trim();
        return clean.length() > max ? clean.substring(0, max) + "..." : clean;
    }
}
