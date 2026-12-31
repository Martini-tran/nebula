package com.nebula.common.media.config;

import com.nebula.common.media.image.CustomImageConfigResolver;
import com.nebula.common.media.image.ImageGenerationGateway;
import com.nebula.common.media.image.MediaImageProperties;
import com.nebula.common.media.image.OpenAiCompatibleImageGateway;
import com.nebula.common.media.preview.MediaThumbnailService;
import com.nebula.common.media.sign.HmacMediaSigner;
import com.nebula.common.media.storage.CustomStorageConfigResolver;
import com.nebula.common.media.storage.MediaStorageProperties;
import com.nebula.common.media.storage.MediaStorageService;
import com.nebula.common.oss.api.ObjectStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Nebula 公共媒体制片引擎自动装配配置
 * 1. 自动注册 {@link MediaStorageService}、{@link ImageGenerationGateway}、{@link MediaThumbnailService} 与 {@link HmacMediaSigner}
 * 2. 全部核心 Bean 均使用 {@link ConditionalOnMissingBean} 保护，允许各业务服务按需扩展或接入用户级 BYOK 解析器
 *
 * @date: 2026-12-31 09:56:00
 * @author xiangqian
 */
@AutoConfiguration
@EnableConfigurationProperties({MediaStorageProperties.class, MediaImageProperties.class})
public class MediaAutoConfiguration {

    /**
     * 日志记录器
     */
    private static final Logger log = LoggerFactory.getLogger(MediaAutoConfiguration.class);

    /**
     * 注册公共图片与视频媒体存储服务
     *
     * @param storageProvider       可选平台对象存储服务提供器
     * @param customResolverProvider 可选用户级自定义存储解析器提供器
     * @param properties            媒体存储配置属性
     * @return 公共媒体存储服务实例
     */
    @Bean
    @ConditionalOnMissingBean(MediaStorageService.class)
    public MediaStorageService mediaStorageService(
            ObjectProvider<ObjectStorageService> storageProvider,
            ObjectProvider<CustomStorageConfigResolver> customResolverProvider,
            MediaStorageProperties properties) {
        ObjectStorageService oss = storageProvider.getIfAvailable();
        CustomStorageConfigResolver customResolver = customResolverProvider.getIfAvailable();
        MediaStorageService service = new MediaStorageService(oss, customResolver, properties);
        log.info("Nebula 公共媒体存储服务初始化完成, ossEnabled={}, bucket={}, namespace={}, byokEnabled={}",
                oss != null, properties.getPublicBucket(), properties.getDefaultNamespace(), customResolver != null);
        return service;
    }

    /**
     * 注册公共 OpenAI 兼容 AI 生图网关
     *
     * @param propertiesProvider     生图配置属性提供器（精准匹配基类避免与业务子类冲突）
     * @param customResolverProvider 可选用户级自定义生图解析器提供器
     * @return AI 生图网关实例
     */
    @Bean
    @ConditionalOnMissingBean(ImageGenerationGateway.class)
    public ImageGenerationGateway imageGenerationGateway(
            ObjectProvider<MediaImageProperties> propertiesProvider,
            ObjectProvider<CustomImageConfigResolver> customResolverProvider) {
        MediaImageProperties properties = propertiesProvider.stream()
                .filter(p -> p.getClass() == MediaImageProperties.class)
                .findFirst()
                .orElseGet(MediaImageProperties::new);
        CustomImageConfigResolver customResolver = customResolverProvider.getIfAvailable();
        OpenAiCompatibleImageGateway gateway = new OpenAiCompatibleImageGateway(properties, customResolver);
        log.info("Nebula 公共 AI 生图网关初始化完成, available={}, provider={}, defaultSize={}, byokEnabled={}",
                gateway.isAvailable(), gateway.provider(), gateway.defaultSize(), customResolver != null);
        return gateway;
    }

    /**
     * 注册公共多模态审图缩略图服务
     *
     * @return 多模态缩略图服务实例
     */
    @Bean
    @ConditionalOnMissingBean(MediaThumbnailService.class)
    public MediaThumbnailService mediaThumbnailService() {
        return new MediaThumbnailService();
    }

    /**
     * 注册公共 HMAC-SHA256 媒体直链签名器
     *
     * @param secret 签名密钥（默认复用平台 api-key 密钥）
     * @return 媒体签名器实例
     */
    @Bean
    @ConditionalOnMissingBean(HmacMediaSigner.class)
    public HmacMediaSigner hmacMediaSigner(
            @Value("${nebula.security.api-key.secret:" + HmacMediaSigner.DEFAULT_SECRET + "}") String secret) {
        return new HmacMediaSigner(secret);
    }
}
