package com.nebula.scribe.mcp.oauth;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.domain.R;
import com.nebula.common.core.exception.BizException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 写作台远程 MCP OAuth 2.0 端点控制器（兼容 Gemini 网页版 / Claude Web / ChatGPT 自定义连接器）
 * 1. {@code GET /oauth/metadata/protected-resource}（经 Nginx 映射自 {@code /.well-known/oauth-protected-resource}）
 * 2. {@code GET /oauth/metadata/authorization-server}（经 Nginx 映射自 {@code /.well-known/oauth-authorization-server}）
 * 3. {@code POST /oauth/register}（RFC 7591 动态客户端注册）
 * 4. {@code POST /oauth/approve}（需登录，由前端 {@code /oauth/authorize} 授权确认页调用签发一次性 code）
 * 5. {@code POST /oauth/token}（支持 form-urlencoded 与 JSON，校验 PKCE 并返回 Bearer Access Token）
 *
 * @author nebula
 */
@Slf4j
@RestController
@RequestMapping("/oauth")
@RequiredArgsConstructor
public class ScribeMcpOAuthController {

    private final ScribeMcpOAuthService oauthService;

    /**
     * 可选显式公网站点根地址（如 https://scribe.orccode.com）；未配时根据反向代理头自动推导
     */
    @Value("${nebula.scribe.oauth.public-base-url:}")
    private String configuredPublicBaseUrl;

    /**
     * RFC 9728 OAuth Protected Resource Metadata
     */
    @GetMapping(value = "/metadata/protected-resource", produces = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> protectedResourceMetadata(HttpServletRequest request) {
        String baseUrl = resolvePublicBaseUrl(request);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("resource", baseUrl + "/api/scribe/mcp");
        meta.put("authorization_servers", List.of(baseUrl));
        meta.put("bearer_methods_supported", List.of("header"));
        meta.put("scopes_supported", ScribeMcpOAuthService.SUPPORTED_SCOPES);
        return meta;
    }

    /**
     * RFC 8414 OAuth Authorization Server Metadata
     */
    @GetMapping(value = "/metadata/authorization-server", produces = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> authorizationServerMetadata(HttpServletRequest request) {
        String baseUrl = resolvePublicBaseUrl(request);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("issuer", baseUrl);
        meta.put("authorization_endpoint", baseUrl + "/oauth/authorize");
        meta.put("token_endpoint", baseUrl + "/api/scribe/oauth/token");
        meta.put("registration_endpoint", baseUrl + "/api/scribe/oauth/register");
        meta.put("response_types_supported", List.of("code"));
        meta.put("grant_types_supported", List.of("authorization_code"));
        meta.put("code_challenge_methods_supported", List.of("S256"));
        meta.put("token_endpoint_auth_methods_supported", List.of("none"));
        meta.put("scopes_supported", ScribeMcpOAuthService.SUPPORTED_SCOPES);
        return meta;
    }

    /**
     * RFC 7591 动态客户端注册（DCR）
     */
    @PostMapping(value = "/register", produces = MediaType.APPLICATION_JSON_VALUE)
    @SuppressWarnings("unchecked")
    public ResponseEntity<Map<String, Object>> register(@RequestBody(required = false) Map<String, Object> body) {
        String clientName = body != null && body.get("client_name") != null
                ? String.valueOf(body.get("client_name")) : null;
        List<String> redirectUris = null;
        if (body != null && body.get("redirect_uris") instanceof List<?> raw) {
            redirectUris = raw.stream().filter(java.util.Objects::nonNull).map(Object::toString).toList();
        }
        return ResponseEntity.status(201).body(oauthService.registerClient(clientName, redirectUris));
    }

    /**
     * 已登录作者在前端授权确认页点击「允许接入」后调用，返回带一次性 code 的回调地址
     */
    @PostMapping("/approve")
    @SaCheckLogin
    public R<Map<String, String>> approve(@RequestBody Map<String, String> body) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BizException(HttpStatus.UNAUTHORIZED, "未获取到当前登录用户");
        }
        String redirectUrl = oauthService.approveAuthorization(
                userId,
                body.get("clientId"),
                body.get("redirectUri"),
                body.get("codeChallenge"),
                body.get("codeChallengeMethod"),
                body.get("scope"),
                body.get("state"));
        return R.success(Map.of("redirectUrl", redirectUrl));
    }

    /**
     * OAuth 2.0 Token 端点（标准 application/x-www-form-urlencoded）
     */
    @PostMapping(
            value = "/token",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> tokenForm(@RequestParam MultiValueMap<String, String> params) {
        return handleTokenExchange(
                params.getFirst("grant_type"),
                params.getFirst("code"),
                params.getFirst("redirect_uri"),
                params.getFirst("client_id"),
                params.getFirst("code_verifier"));
    }

    /**
     * OAuth 2.0 Token 端点（兼容 application/json 请求）
     */
    @PostMapping(
            value = "/token",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> tokenJson(@RequestBody Map<String, Object> body) {
        return handleTokenExchange(
                str(body.get("grant_type")),
                str(body.get("code")),
                str(body.get("redirect_uri")),
                str(body.get("client_id")),
                str(body.get("code_verifier")));
    }

    private ResponseEntity<Map<String, Object>> handleTokenExchange(String grantType,
                                                                    String code,
                                                                    String redirectUri,
                                                                    String clientId,
                                                                    String codeVerifier) {
        try {
            Map<String, Object> resp = oauthService.exchangeToken(
                    grantType, code, redirectUri, clientId, codeVerifier);
            return ResponseEntity.ok()
                    .header("Cache-Control", "no-store")
                    .header("Pragma", "no-cache")
                    .body(resp);
        } catch (BizException e) {
            log.warn("MCP OAuth token 换取被拒: {}", e.getMessage());
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("error", "invalid_grant");
            err.put("error_description", e.getMessage());
            return ResponseEntity.badRequest().body(err);
        }
    }

    private String resolvePublicBaseUrl(HttpServletRequest request) {
        if (StringUtils.hasText(configuredPublicBaseUrl)) {
            return configuredPublicBaseUrl.trim().replaceAll("/+$", "");
        }
        String proto = request.getHeader("X-Forwarded-Proto");
        if (!StringUtils.hasText(proto)) {
            proto = request.getScheme();
        }
        String host = request.getHeader("X-Forwarded-Host");
        if (!StringUtils.hasText(host)) {
            host = request.getHeader("Host");
        }
        if (!StringUtils.hasText(host)) {
            int port = request.getServerPort();
            host = request.getServerName() + ((port == 80 || port == 443) ? "" : ":" + port);
        }
        return proto + "://" + host;
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
