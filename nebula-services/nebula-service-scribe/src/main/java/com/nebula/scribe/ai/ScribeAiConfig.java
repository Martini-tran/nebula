package com.nebula.scribe.ai;

import com.nebula.common.ai.api.AiService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 写作台 AI 模型网关装配配置
 * 1. 默认装配基于 {@code nebula-sdk-ai} 的 {@link NebulaSdkAiGateway}
 * 2. 支持外部通过自定义 {@link ScribeAiGateway} Bean 覆盖，便于接入多模型中转或本地模型
 *
 * @date: 2026-12-26 18:18:00
 * @author xiangqian
 */
@Configuration
public class ScribeAiConfig {

    /**
     * 注册默认写作台模型网关
     *
     * @param aiServiceProvider 可选注入的公共 AiService
     * @return 默认模型网关实例
     */
    @Bean
    @ConditionalOnMissingBean(ScribeAiGateway.class)
    public ScribeAiGateway scribeAiGateway(ObjectProvider<AiService> aiServiceProvider) {
        return new NebulaSdkAiGateway(aiServiceProvider);
    }
}
