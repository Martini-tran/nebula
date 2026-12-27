package com.nebula.scribe.ai;

import com.nebula.scribe.service.ScribeUserAiConfigService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 写作台 AI 生图网关装配配置
 * 1. 绑定 {@link ScribeImageProperties} 并装配支持作者级 BYOK 动态覆盖的 {@link RovaOpenAiImageGateway}
 * 2. 支持外部自定义 {@link ScribeImageGateway} Bean 覆盖扩展，启动时打印脱敏就绪状态日志
 *
 * @date: 2026-12-26 19:02:00
 * @author xiangqian
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(ScribeImageProperties.class)
public class ScribeImageConfig {

    /**
     * 注册默认写作台 AI 生图网关
     *
     * @param properties                  系统默认生图配置属性
     * @param userAiConfigServiceProvider 可选注入的作者级动态配置服务
     * @return 生图网关实例
     */
    @Bean
    @ConditionalOnMissingBean(ScribeImageGateway.class)
    public ScribeImageGateway scribeImageGateway(ScribeImageProperties properties,
                                                 ObjectProvider<ScribeUserAiConfigService> userAiConfigServiceProvider) {
        RovaOpenAiImageGateway gateway = new RovaOpenAiImageGateway(
                properties, userAiConfigServiceProvider.getIfAvailable());
        log.info("写作台 AI 生图网关初始化完成, available={}, provider={}, baseUrl={}, defaultSize={}, byokEnabled=true",
                gateway.isAvailable(), gateway.provider(), properties.getBaseUrl(), gateway.defaultSize());
        return gateway;
    }
}
