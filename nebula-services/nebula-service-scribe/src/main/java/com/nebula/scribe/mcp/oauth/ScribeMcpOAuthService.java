package com.nebula.scribe.mcp.oauth;

import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.ScribeApiKeyCreateRequest;
import com.nebula.scribe.mcp.spi.ScribeMcpScopes;
import com.nebula.scribe.service.ScribeApiKeyService;
import com.nebula.scribe.vo.ScribeApiKeyCreatedVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 写作台远程 MCP OAuth 2.0 + PKCE（S256）+ 动态客户端注册（RFC 7591）服务
 * 1. 让 Gemini 网页版、Claude.ai、ChatGPT 等仅支持 OAuth 2.0 的远程连接器可以标准授权接入 {@code /scribe/mcp}
 * 2. 授权码一次性有效（5 分钟 TTL，优先落 Redis，无 Redis 时降级内存）；换取 token 时复用 {@link ScribeApiKeyService}
 *    为该作者签发一把可随时在「MCP 接入」页查看与吊销的 30 天有效期 SK 作为 Bearer Access Token
 *
 * @author nebula
 */
@Slf4j
@Service
public class ScribeMcpOAuthService {

    private static final String REDIS_CLIENT_PREFIX = "nebula:scribe:oauth:client:";
    private static final String REDIS_CODE_PREFIX = "nebula:scribe:oauth:code:";
    private static final Duration CLIENT_TTL = Duration.ofDays(30);
    private static final Duration CODE_TTL = Duration.ofMinutes(5);
    private static final int ACCESS_TOKEN_EXPIRE_DAYS = 30;
    private static final long ACCESS_TOKEN_EXPIRES_IN_SECONDS = ACCESS_TOKEN_EXPIRE_DAYS * 86400L;

    public static final List<String> SUPPORTED_SCOPES = List.of(
            ScribeMcpScopes.READ,
            ScribeMcpScopes.CHAPTER_WRITE,
            ScribeMcpScopes.LORE_WRITE,
            ScribeMcpScopes.DRAMA_WRITE);

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ScribeApiKeyService apiKeyService;
    private final ObjectProvider<StringRedisTemplate> redisProvider;

    /**
     * 无 Redis 环境（如离线单测）的内存兜底存储
     */
    private final Map<String, OAuthClientRecord> localClients = new ConcurrentHashMap<>();
    private final Map<String, AuthCodeRecord> localCodes = new ConcurrentHashMap<>();

    public ScribeMcpOAuthService(ScribeApiKeyService apiKeyService,
                                 ObjectProvider<StringRedisTemplate> redisProvider) {
        this.apiKeyService = apiKeyService;
        this.redisProvider = redisProvider;
    }

    /**
     * RFC 7591 动态客户端注册（DCR）
     */
    public Map<String, Object> registerClient(String clientName, List<String> redirectUris) {
        if (redirectUris == null || redirectUris.isEmpty()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "redirect_uris 不能为空");
        }
        List<String> validUris = new ArrayList<>();
        for (String uri : redirectUris) {
            if (!isSafeRedirectUri(uri)) {
                throw new BizException(HttpStatus.BAD_REQUEST, "存在不安全的 redirect_uri: " + uri);
            }
            validUris.add(uri.trim());
        }

        String safeName = StringUtils.hasText(clientName) ? clientName.trim() : "MCP OAuth Client";
        if (safeName.length() > 64) {
            safeName = safeName.substring(0, 64);
        }
        String clientId = "scribe_oauth_" + randomUrlSafe(18);
        long issuedAt = Instant.now().getEpochSecond();

        OAuthClientRecord record = new OAuthClientRecord(clientId, safeName, validUris, issuedAt);
        saveClient(record);
        log.info("MCP OAuth 客户端动态注册成功, clientId={}, name={}, redirectCount={}",
                clientId, safeName, validUris.size());

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("client_id", clientId);
        resp.put("client_id_issued_at", issuedAt);
        resp.put("client_name", safeName);
        resp.put("redirect_uris", validUris);
        resp.put("grant_types", List.of("authorization_code"));
        resp.put("response_types", List.of("code"));
        resp.put("token_endpoint_auth_method", "none");
        return resp;
    }

    /**
     * 已登录作者在授权确认页点击「允许接入」后，签发一次性 Authorization Code 并拼接回调地址
     */
    public String approveAuthorization(Long userId,
                                       String clientId,
                                       String redirectUri,
                                       String codeChallenge,
                                       String codeChallengeMethod,
                                       String scope,
                                       String state) {
        if (userId == null) {
            throw new BizException(HttpStatus.UNAUTHORIZED, "请先登录写作台账号");
        }
        if (!StringUtils.hasText(clientId) || !StringUtils.hasText(redirectUri)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "缺少 client_id 或 redirect_uri");
        }
        if (!isSafeRedirectUri(redirectUri)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "redirect_uri 不合法");
        }

        String method = StringUtils.hasText(codeChallengeMethod) ? codeChallengeMethod.trim() : "S256";
        if (!"S256".equalsIgnoreCase(method)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "仅支持 PKCE S256 校验方式");
        }
        if (!StringUtils.hasText(codeChallenge) || codeChallenge.trim().length() < 32) {
            throw new BizException(HttpStatus.BAD_REQUEST, "缺少有效的 PKCE code_challenge");
        }

        // 若客户端通过 DCR 注册，强校验 redirect_uri 必须严格匹配已注册白名单
        OAuthClientRecord registered = loadClient(clientId.trim());
        String clientName = "MCP Client";
        if (registered != null) {
            if (!registered.redirectUris().contains(redirectUri.trim())) {
                throw new BizException(HttpStatus.BAD_REQUEST, "redirect_uri 与注册信息不匹配");
            }
            clientName = registered.clientName();
        }

        String code = "sc_" + randomUrlSafe(24);
        long expiresAt = Instant.now().plus(CODE_TTL).getEpochSecond();
        AuthCodeRecord codeRecord = new AuthCodeRecord(
                code,
                userId,
                clientId.trim(),
                clientName,
                redirectUri.trim(),
                codeChallenge.trim(),
                "S256",
                StringUtils.hasText(scope) ? scope.trim() : String.join(" ", SUPPORTED_SCOPES),
                expiresAt);
        saveAuthCode(codeRecord);

        log.info("MCP OAuth 授权码已签发, userId={}, clientId={}, clientName={}", userId, clientId, clientName);

        String sep = redirectUri.contains("?") ? "&" : "?";
        StringBuilder callback = new StringBuilder(redirectUri.trim())
                .append(sep)
                .append("code=").append(urlEncode(code));
        if (StringUtils.hasText(state)) {
            callback.append("&state=").append(urlEncode(state.trim()));
        }
        return callback.toString();
    }

    /**
     * 用一次性 Authorization Code + PKCE code_verifier 换取 Bearer Access Token（底层签发可吊销的写作台 SK）
     */
    public Map<String, Object> exchangeToken(String grantType,
                                             String code,
                                             String redirectUri,
                                             String clientId,
                                             String codeVerifier) {
        if (!"authorization_code".equals(grantType)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "unsupported_grant_type");
        }
        if (!StringUtils.hasText(code) || !StringUtils.hasText(codeVerifier)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "invalid_request: 缺少 code 或 code_verifier");
        }

        AuthCodeRecord record = consumeAuthCode(code.trim());
        if (record == null || Instant.now().getEpochSecond() > record.expiresAt()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "invalid_grant: 授权码无效或已过期");
        }
        if (StringUtils.hasText(clientId) && !record.clientId().equals(clientId.trim())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "invalid_grant: client_id 不匹配");
        }
        if (StringUtils.hasText(redirectUri) && !record.redirectUri().equals(redirectUri.trim())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "invalid_grant: redirect_uri 不匹配");
        }
        if (!verifyPkceS256(codeVerifier.trim(), record.codeChallenge())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "invalid_grant: PKCE code_verifier 校验失败");
        }

        // 为该作者签发一把绑定 OAuth 客户端名的写作台 SK，可在「MCP 接入」页随时查看和吊销
        ScribeApiKeyCreateRequest keyReq = new ScribeApiKeyCreateRequest();
        String label = "OAuth · " + record.clientName();
        keyReq.setName(label.length() > 48 ? label.substring(0, 48) : label);
        keyReq.setScopes(SUPPORTED_SCOPES);
        keyReq.setExpireDays(ACCESS_TOKEN_EXPIRE_DAYS);
        keyReq.setRemark("通过远程 MCP OAuth 2.0（PKCE）自动签发，clientId=" + record.clientId());

        ScribeApiKeyCreatedVO created = apiKeyService.createForUser(record.userId(), keyReq);
        log.info("MCP OAuth 换取 Bearer Token 成功, userId={}, clientId={}, keyId={}",
                record.userId(), record.clientId(), created.getId());

        Map<String, Object> tokenResp = new LinkedHashMap<>();
        tokenResp.put("access_token", created.getApiKey());
        tokenResp.put("token_type", "Bearer");
        tokenResp.put("expires_in", ACCESS_TOKEN_EXPIRES_IN_SECONDS);
        tokenResp.put("scope", record.scope());
        return tokenResp;
    }

    /**
     * PKCE S256 校验：BASE64URL-NOPAD(SHA256(code_verifier)) == code_challenge
     */
    static boolean verifyPkceS256(String codeVerifier, String expectedChallenge) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(codeVerifier.getBytes(StandardCharsets.US_ASCII));
            String computed = Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
            return MessageDigest.isEqual(
                    computed.getBytes(StandardCharsets.UTF_8),
                    expectedChallenge.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 校验 redirect_uri 安全性：仅允许 https，或本地调试用的 http://localhost / http://127.0.0.1
     */
    static boolean isSafeRedirectUri(String raw) {
        if (!StringUtils.hasText(raw)) {
            return false;
        }
        try {
            URI uri = URI.create(raw.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (!StringUtils.hasText(scheme) || !StringUtils.hasText(host)) {
                return false;
            }
            if ("https".equalsIgnoreCase(scheme)) {
                return true;
            }
            return "http".equalsIgnoreCase(scheme)
                    && ("localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host));
        } catch (Exception e) {
            return false;
        }
    }

    private void saveClient(OAuthClientRecord record) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis != null) {
            try {
                redis.opsForValue().set(REDIS_CLIENT_PREFIX + record.clientId(), JSON.writeValueAsString(record), CLIENT_TTL);
                return;
            } catch (Exception e) {
                log.warn("OAuth 客户端写入 Redis 失败，降级本地内存: {}", e.getMessage());
            }
        }
        localClients.put(record.clientId(), record);
    }

    private OAuthClientRecord loadClient(String clientId) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis != null) {
            try {
                String raw = redis.opsForValue().get(REDIS_CLIENT_PREFIX + clientId);
                if (StringUtils.hasText(raw)) {
                    return JSON.readValue(raw, OAuthClientRecord.class);
                }
            } catch (Exception e) {
                log.warn("OAuth 客户端读取 Redis 失败: {}", e.getMessage());
            }
        }
        return localClients.get(clientId);
    }

    private void saveAuthCode(AuthCodeRecord record) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis != null) {
            try {
                redis.opsForValue().set(REDIS_CODE_PREFIX + record.code(), JSON.writeValueAsString(record), CODE_TTL);
                return;
            } catch (Exception e) {
                log.warn("OAuth 授权码写入 Redis 失败，降级本地内存: {}", e.getMessage());
            }
        }
        localCodes.put(record.code(), record);
    }

    private AuthCodeRecord consumeAuthCode(String code) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis != null) {
            try {
                String key = REDIS_CODE_PREFIX + code;
                String raw = redis.opsForValue().getAndDelete(key);
                if (StringUtils.hasText(raw)) {
                    return JSON.readValue(raw, AuthCodeRecord.class);
                }
            } catch (Exception e) {
                log.warn("OAuth 授权码消费 Redis 失败: {}", e.getMessage());
            }
        }
        return localCodes.remove(code);
    }

    private static String randomUrlSafe(int bytes) {
        byte[] buf = new byte[bytes];
        RANDOM.nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    private static String urlEncode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    public record OAuthClientRecord(
            String clientId,
            String clientName,
            List<String> redirectUris,
            long issuedAt
    ) {
    }

    public record AuthCodeRecord(
            String code,
            Long userId,
            String clientId,
            String clientName,
            String redirectUri,
            String codeChallenge,
            String codeChallengeMethod,
            String scope,
            long expiresAt
    ) {
    }
}
