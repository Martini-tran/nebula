package com.nebula.scribe.ai;

import com.nebula.common.ai.api.AiService;
import com.nebula.common.ai.domain.AiRequest;
import com.nebula.common.ai.properties.AiProperties;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

/**
 * 基于 {@code nebula-sdk-ai} 的默认写作台模型网关实现
 * 1. 当 {@code nebula.ai.enabled=true} 且已配置有效模型密钥时直接发起 OpenAI 兼容推理
 * 2. 未启用 AI 配置或缺失密钥时不阻断写作台启动，调用时给出明确可操作的 503 提示
 *
 * @date: 2026-12-26 18:18:00
 * @author xiangqian
 */
@Slf4j
public class NebulaSdkAiGateway implements ScribeAiGateway {

    /**
     * 延迟获取的通用 AI 服务（仅当 nebula.ai.enabled=true 时由自动装配注册）
     */
    private final ObjectProvider<AiService> aiServiceProvider;

    /**
     * 延迟获取的 AI 配置属性（用于校验密钥就绪状态与诊断输出）
     */
    private final ObjectProvider<AiProperties> aiPropertiesProvider;

    /**
     * 构造默认模型网关
     *
     * @param aiServiceProvider    Spring 延迟依赖提供者（AiService）
     * @param aiPropertiesProvider Spring 延迟依赖提供者（AiProperties）
     */
    public NebulaSdkAiGateway(ObjectProvider<AiService> aiServiceProvider,
                              ObjectProvider<AiProperties> aiPropertiesProvider) {
        this.aiServiceProvider = aiServiceProvider;
        this.aiPropertiesProvider = aiPropertiesProvider;
    }

    /**
     * 检查 {@link AiService} Bean 与 API 密钥是否均已就绪
     *
     * @return 是否可用
     */
    @Override
    public boolean isAvailable() {
        if (aiServiceProvider.getIfAvailable() == null) {
            return false;
        }
        AiProperties properties = aiPropertiesProvider.getIfAvailable();
        if (properties != null && properties.getOpenai() != null) {
            return StringUtils.hasText(properties.getOpenai().getApiKey());
        }
        return true;
    }

    /**
     * 构造标准 system/user 消息列表并调用 {@link AiService#chat(AiRequest)}
     *
     * @param systemPrompt 系统提示词
     * @param userPrompt   用户指令
     * @param temperature  采样温度
     * @param maxTokens    最大输出 Token 数
     * @return 补全结果
     */
    @Override
    public AiCompletion complete(String systemPrompt, String userPrompt, double temperature, Integer maxTokens) {
        if (!isAvailable()) {
            throw new BizException(HttpStatus.SERVICE_UNAVAILABLE,
                    "站内 AI 模型尚未启用或缺少 API 密钥，请配置 nebula.ai.enabled=true 与 nebula.ai.openai.api-key 后重试");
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
        log.info("写作台 AI 模型调用完成, model={}, tokensUsed={}, costMs={}",
                model, tokensUsed, System.currentTimeMillis() - startMs);
        return new AiCompletion(content, tokensUsed, model);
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
