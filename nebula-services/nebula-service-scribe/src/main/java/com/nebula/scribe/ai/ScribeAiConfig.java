package com.nebula.scribe.ai;

import com.nebula.common.ai.api.AiService;
import com.nebula.common.ai.properties.AiProperties;
import com.nebula.scribe.service.ScribeUserAiConfigService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 写作台 AI 模型网关装配配置
 * 1. 默认装配支持作者级 BYOK 动态覆盖与系统默认回退的 {@link NebulaSdkAiGateway}
 * 2. 支持外部通过自定义 {@link ScribeAiGateway} Bean 覆盖，便于接入多模型中转或本地模型
 *
 * @date: 2026-12-26 18:18:00
 * @author xiangqian
 */
@Slf4j
@Configuration
public class ScribeAiConfig {

    /**
     * 注册默认写作台模型网关并打印脱敏后的启动就绪状态
     *
     * @param aiServiceProvider         可选注入的公共 AiService
     * @param aiPropertiesProvider      可选注入的公共 AiProperties
     * @param userAiConfigServiceProvider 可选注入的作者级配置服务
     * @return 默认模型网关实例
     */
    @Bean
    @ConditionalOnMissingBean(ScribeAiGateway.class)
    public ScribeAiGateway scribeAiGateway(ObjectProvider<AiService> aiServiceProvider,
                                           ObjectProvider<AiProperties> aiPropertiesProvider,
                                           ObjectProvider<ScribeUserAiConfigService> userAiConfigServiceProvider) {
        NebulaSdkAiGateway gateway = new NebulaSdkAiGateway(
                aiServiceProvider, aiPropertiesProvider, userAiConfigServiceProvider.getIfAvailable());
        AiProperties props = aiPropertiesProvider.getIfAvailable();
        String provider = props != null ? props.getProvider() : "none";
        String model = props != null && props.getOpenai() != null ? props.getOpenai().getModel() : "none";
        String baseUrl = props != null && props.getOpenai() != null ? props.getOpenai().getBaseUrl() : "none";
        log.info("写作台 AI 网关初始化完成, available={}, provider={}, model={}, baseUrl={}, byokEnabled=true",
                gateway.isAvailable(), provider, model, baseUrl);
        return gateway;
    }
}
