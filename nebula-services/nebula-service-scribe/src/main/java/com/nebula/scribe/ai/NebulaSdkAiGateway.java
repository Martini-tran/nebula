package com.nebula.scribe.ai;

import com.nebula.common.ai.api.AiService;
import com.nebula.common.ai.domain.AiRequest;
import com.nebula.common.ai.properties.AiProperties;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.service.ScribeUserAiConfigService;
import com.nebula.scribe.service.ScribeUserAiConfigService.ResolvedLlmConfig;
import lombok.extern.slf4j.Slf4j;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.util.TimeValue;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 基于 {@code nebula-sdk-ai} 与作者级 BYOK 动态覆盖的写作台模型网关实现
 * 1. 优先读取当前登录作者在写作台设置的自定义 OpenAI 兼容文本大模型（无需重启实时生效）
 * 2. 作者未开启自定义时自动回退系统默认 {@link AiService}；双方均未就绪时抛出清晰的 503 提示
 *
 * @date: 2026-12-26 18:18:00
 * @author xiangqian
 */
@Slf4j
public class NebulaSdkAiGateway implements ScribeAiGateway {

    /**
     * JSON 序列化与解析器
     */
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * 延迟获取的通用 AI 服务（系统默认回退）
     */
    private final ObjectProvider<AiService> aiServiceProvider;

    /**
     * 延迟获取的 AI 配置属性（校验系统默认密钥就绪状态）
     */
    private final ObjectProvider<AiProperties> aiPropertiesProvider;

    /**
     * 可选作者级动态配置服务（为 null 时仅使用系统默认配置）
     */
    private final ScribeUserAiConfigService userAiConfigService;

    /**
     * 供作者自定义模型直连使用的 HTTP 客户端
     */
    private final CloseableHttpClient httpClient;

    /**
     * 构造默认模型网关（兼容无 BYOK 服务的单测重载）
     *
     * @param aiServiceProvider    Spring 延迟依赖提供者（AiService）
     * @param aiPropertiesProvider Spring 延迟依赖提供者（AiProperties）
     */
    public NebulaSdkAiGateway(ObjectProvider<AiService> aiServiceProvider,
                              ObjectProvider<AiProperties> aiPropertiesProvider) {
        this(aiServiceProvider, aiPropertiesProvider, null);
    }

    /**
     * 构造支持作者级 BYOK 覆盖的写作台模型网关
     *
     * @param aiServiceProvider    系统默认 AiService 提供者
     * @param aiPropertiesProvider 系统默认 AiProperties 提供者
     * @param userAiConfigService  作者级动态配置服务（可为 null）
     */
    public NebulaSdkAiGateway(ObjectProvider<AiService> aiServiceProvider,
                              ObjectProvider<AiProperties> aiPropertiesProvider,
                              ScribeUserAiConfigService userAiConfigService) {
        this.aiServiceProvider = aiServiceProvider;
        this.aiPropertiesProvider = aiPropertiesProvider;
        this.userAiConfigService = userAiConfigService;
        this.httpClient = HttpClients.custom()
                .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                        .setDefaultConnectionConfig(ConnectionConfig.custom()
                                .setConnectTimeout(Timeout.ofSeconds(15))
                                .setSocketTimeout(Timeout.ofSeconds(180))
                                .setValidateAfterInactivity(TimeValue.ofSeconds(5))
                                .build())
                        .build())
                .evictExpiredConnections()
                .evictIdleConnections(TimeValue.ofSeconds(20))
                .build();
    }

    /**
     * 检查当前作者自定义模型或系统默认模型是否至少有一项就绪
     *
     * @return 是否可用
     */
    @Override
    public boolean isAvailable() {
        if (resolveCurrentCustomLlm() != null) {
            return true;
        }
        return isSystemDefaultAvailable();
    }

    /**
     * 构造标准 system/user 消息列表并执行推理（优先使用作者自定义配置，未配则回退系统默认）
     *
     * @param systemPrompt 系统提示词
     * @param userPrompt   用户指令
     * @param temperature  采样温度
     * @param maxTokens    最大输出 Token 数
     * @return 补全结果
     */
    @Override
    public AiCompletion complete(String systemPrompt, String userPrompt, double temperature, Integer maxTokens) {
        ResolvedLlmConfig custom = resolveCurrentCustomLlm();
        if (custom != null) {
            return completeWithCustomLlm(custom, systemPrompt, userPrompt, temperature, maxTokens);
        }
        if (!isSystemDefaultAvailable()) {
            throw new BizException(HttpStatus.SERVICE_UNAVAILABLE,
                    "站内 AI 模型尚未启用或缺少 API 密钥，请在「模型与存储」页面配置个人模型，或配置服务端默认模型后重试");
        }
        AiService aiService = aiServiceProvider.getIfAvailable();

        long startMs = System.currentTimeMillis();
        AiRequest request = new AiRequest()
                .setAgentCode("scribe-writing-assist")
                .setUserId(UserContext.getUserId() != null ? String.valueOf(UserContext.getUserId()) : null)
                .setTemperature(temperature)
                .setMaxTokens(maxTokens)
                .setMessages(List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user", "content", userPrompt)));

        Map<String, Object> response = aiService.chat(request);
        String content = response != null && response.get("content") != null
                ? String.valueOf(response.get("content")).trim()
                : "";
        if (!StringUtils.hasText(content)) {
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "AI 模型返回空内容，请稍后重试");
        }

        Integer tokensUsed = extractTotalTokens(response);
        String model = response.get("model") != null ? String.valueOf(response.get("model")) : null;
        log.info("写作台 AI 模型调用完成（系统默认）, model={}, tokensUsed={}, costMs={}",
                model, tokensUsed, System.currentTimeMillis() - startMs);
        return new AiCompletion(content, tokensUsed, model);
    }

    /**
     * 使用当前作者自定义的 OpenAI 兼容端点直连执行推理
     *
     * @param cfg          作者自定义配置
     * @param systemPrompt 系统提示词
     * @param userPrompt   用户提示词
     * @param temperature  采样温度
     * @param maxTokens    最大输出 Token
     * @return 补全结果
     */
    private AiCompletion completeWithCustomLlm(ResolvedLlmConfig cfg,
                                               String systemPrompt,
                                               String userPrompt,
                                               double temperature,
                                               Integer maxTokens) {
        long startMs = System.currentTimeMillis();
        String baseUrl = cfg.baseUrl().trim();
        while (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        String endpoint = baseUrl + "/chat/completions";

        double finalTemp = Double.isFinite(temperature) ? temperature : (cfg.temperature() != null ? cfg.temperature() : 0.7d);
        Integer finalMaxTokens = maxTokens != null && maxTokens > 0 ? maxTokens : cfg.maxTokens();
        int timeoutMs = cfg.timeoutMs() != null && cfg.timeoutMs() >= 5000 ? cfg.timeoutMs() : 120000;

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", cfg.model());
        payload.put("temperature", finalTemp);
        if (finalMaxTokens != null && finalMaxTokens > 0) {
            payload.put("max_tokens", finalMaxTokens);
        }
        payload.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)));

        HttpPost post = new HttpPost(endpoint);
        post.setConfig(RequestConfig.custom()
                .setResponseTimeout(Timeout.ofMilliseconds(timeoutMs))
                .setConnectionRequestTimeout(Timeout.ofSeconds(15))
                .build());
        post.setHeader("Authorization", "Bearer " + cfg.apiKey());
        post.setHeader("Content-Type", "application/json");
        try {
            post.setEntity(new StringEntity(JSON.writeValueAsString(payload), ContentType.APPLICATION_JSON));
            return httpClient.execute(post, response -> {
                int code = response.getCode();
                String body = response.getEntity() != null
                        ? EntityUtils.toString(response.getEntity(), StandardCharsets.UTF_8) : "";
                if (code < 200 || code >= 300) {
                    log.warn("作者自定义文本模型返回异常状态, userId={}, status={}, provider={}",
                            UserContext.getUserId(), code, cfg.provider());
                    throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR,
                            "自定义 AI 模型调用失败（HTTP " + code + "）");
                }
                JsonNode root = JSON.readTree(body);
                JsonNode contentNode = root.path("choices").path(0).path("message").path("content");
                String content = contentNode.isMissingNode() || contentNode.isNull() ? "" : contentNode.asString().trim();
                if (!StringUtils.hasText(content)) {
                    throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "自定义 AI 模型返回空内容，请稍后重试");
                }
                JsonNode totalTokensNode = root.path("usage").path("total_tokens");
                Integer tokensUsed = totalTokensNode.isNumber() ? totalTokensNode.asInt() : null;
                JsonNode modelNode = root.path("model");
                String usedModel = modelNode.isString() ? modelNode.asString() : cfg.model();
                log.info("写作台 AI 模型调用完成（作者自定义）, userId={}, provider={}, model={}, tokensUsed={}, costMs={}",
                        UserContext.getUserId(), cfg.provider(), usedModel, tokensUsed, System.currentTimeMillis() - startMs);
                return new AiCompletion(content, tokensUsed, usedModel);
            });
        } catch (BizException e) {
            throw e;
        } catch (IOException e) {
            log.error("作者自定义文本模型网络异常, userId={}, provider={}", UserContext.getUserId(), cfg.provider(), e);
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "自定义 AI 模型网络超时或连接中断，请检查配置");
        }
    }

    /**
     * 解析当前请求上下文所属作者的自定义文本模型配置
     *
     * @return 自定义配置或 null
     */
    private ResolvedLlmConfig resolveCurrentCustomLlm() {
        if (userAiConfigService == null) {
            return null;
        }
        Long userId = UserContext.getUserId();
        return userId != null ? userAiConfigService.resolveCustomLlm(userId) : null;
    }

    /**
     * 检查系统默认文本模型是否就绪
     *
     * @return true 表示系统默认可用
     */
    private boolean isSystemDefaultAvailable() {
        if (aiServiceProvider == null || aiServiceProvider.getIfAvailable() == null) {
            return false;
        }
        AiProperties properties = aiPropertiesProvider != null ? aiPropertiesProvider.getIfAvailable() : null;
        if (properties != null && properties.getOpenai() != null) {
            return StringUtils.hasText(properties.getOpenai().getApiKey());
        }
        return true;
    }

    /**
     * 从 OpenAI 兼容响应的 usage 字段提取总消耗 Token 数
     *
     * @param response 模型响应 Map
     * @return 总 Token 数或 null
     */
    private static Integer extractTotalTokens(Map<String, Object> response) {
        Object usageObj = response.get("usage");
        if (usageObj instanceof Map<?, ?> usage) {
            Object total = usage.get("total_tokens");
            if (total instanceof Number num) {
                return num.intValue();
            }
        }
        return null;
    }
}
