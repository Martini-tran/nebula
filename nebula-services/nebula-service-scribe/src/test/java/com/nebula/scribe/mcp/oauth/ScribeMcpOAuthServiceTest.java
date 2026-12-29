package com.nebula.scribe.mcp.oauth;

import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.service.ScribeApiKeyService;
import com.nebula.scribe.vo.ScribeApiKeyCreatedVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 远程 MCP OAuth 2.0 + PKCE（S256）+ 动态客户端注册单元测试
 */
class ScribeMcpOAuthServiceTest {

    private ScribeApiKeyService apiKeyService;
    private ScribeMcpOAuthService oauthService;

    @BeforeEach
    void setUp() {
        apiKeyService = mock(ScribeApiKeyService.class);
        ObjectProvider<StringRedisTemplate> emptyRedis = new ObjectProvider<>() {
            @Override
            public StringRedisTemplate getObject(Object... args) {
                return null;
            }

            @Override
            public StringRedisTemplate getIfAvailable() {
                return null;
            }

            @Override
            public StringRedisTemplate getIfUnique() {
                return null;
            }

            @Override
            public StringRedisTemplate getObject() {
                return null;
            }
        };
        oauthService = new ScribeMcpOAuthService(apiKeyService, emptyRedis);
    }

    @Test
    void shouldCompleteFullDcrAndPkceAuthorizationFlow() throws Exception {
        // 1. 动态注册客户端（模拟 Gemini 网页版）
        String redirectUri = "https://gemini.google.com/oauth/callback";
        Map<String, Object> reg = oauthService.registerClient("Gemini Web", List.of(redirectUri));
        String clientId = String.valueOf(reg.get("client_id"));
        assertTrue(clientId.startsWith("scribe_oauth_"));

        // 2. 生成 PKCE S256 code_verifier 与 code_challenge
        String verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk-test-verifier-12345";
        String challenge = sha256Base64Url(verifier);

        // 3. 作者在前端点击允许授权，签发一次性 code
        String callbackUrl = oauthService.approveAuthorization(
                42L, clientId, redirectUri, challenge, "S256", "scribe:read", "state-xyz");
        URI parsed = URI.create(callbackUrl);
        assertEquals("gemini.google.com", parsed.getHost());
        String code = extractQueryParam(parsed.getQuery(), "code");
        String state = extractQueryParam(parsed.getQuery(), "state");
        assertNotNull(code);
        assertEquals("state-xyz", state);

        // 4. 用 code + code_verifier 换取 Bearer Access Token（底层签发作者写作台 SK）
        ScribeApiKeyCreatedVO createdKey = new ScribeApiKeyCreatedVO();
        createdKey.setId("9001");
        createdKey.setApiKey("AK-test-oauth-bearer-secret");
        when(apiKeyService.createForUser(eq(42L), any())).thenReturn(createdKey);

        Map<String, Object> token = oauthService.exchangeToken(
                "authorization_code", code, redirectUri, clientId, verifier);
        assertEquals("AK-test-oauth-bearer-secret", token.get("access_token"));
        assertEquals("Bearer", token.get("token_type"));
        assertEquals(30 * 86400L, token.get("expires_in"));

        // 5. 授权码一次性消费，重放必须被拒绝
        assertThrows(BizException.class, () ->
                oauthService.exchangeToken("authorization_code", code, redirectUri, clientId, verifier));
    }

    @Test
    void shouldRejectWrongPkceVerifierAndUnsafeRedirectUri() throws Exception {
        assertThrows(BizException.class, () ->
                oauthService.registerClient("Evil", List.of("http://evil.example.com/cb")));
        assertThrows(BizException.class, () ->
                oauthService.registerClient("Evil2", List.of("javascript:alert(1)")));

        String redirectUri = "https://gemini.google.com/oauth/callback";
        Map<String, Object> reg = oauthService.registerClient("Gemini", List.of(redirectUri));
        String clientId = String.valueOf(reg.get("client_id"));

        // 注册后回调地址不匹配应拒绝
        String challenge = sha256Base64Url("valid-verifier-string-for-pkce-s256-test-0001");
        assertThrows(BizException.class, () ->
                oauthService.approveAuthorization(42L, clientId, "https://other.example.com/cb", challenge, "S256", null, null));

        // 合法签发但用错误 verifier 换 token 应拒绝
        String callbackUrl = oauthService.approveAuthorization(42L, clientId, redirectUri, challenge, "S256", null, null);
        String code = extractQueryParam(URI.create(callbackUrl).getQuery(), "code");
        assertThrows(BizException.class, () ->
                oauthService.exchangeToken("authorization_code", code, redirectUri, clientId, "wrong-verifier"));
    }

    private static String sha256Base64Url(String verifier) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        return Base64.getUrlEncoder().withoutPadding().encodeToString(md.digest(verifier.getBytes(StandardCharsets.US_ASCII)));
    }

    private static String extractQueryParam(String query, String key) {
        if (query == null) {
            return null;
        }
        for (String pair : query.split("&")) {
            int idx = pair.indexOf('=');
            if (idx > 0 && key.equals(pair.substring(0, idx))) {
                return pair.substring(idx + 1);
            }
        }
        return null;
    }
}
