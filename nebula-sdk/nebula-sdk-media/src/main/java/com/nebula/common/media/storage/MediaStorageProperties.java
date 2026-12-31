package com.nebula.common.media.storage;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 公共媒体存储配置属性
 * 1. 统一配置公开存储桶、默认命名空间、图片/视频/Base64 体积上限及内联降级阈值
 * 2. 供 {@link MediaStorageService} 与各业务服务按需通过 {@code nebula.media.storage.*} 定制
 *
 * @date: 2026-12-31 09:56:00
 * @author xiangqian
 */
@Data
@ConfigurationProperties(prefix = "nebula.media.storage")
public class MediaStorageProperties {

    /**
     * 默认公开存储桶名称
     */
    private String publicBucket = "public";

    /**
     * 默认对象路径命名空间前缀
     */
    private String defaultNamespace = "media";

    /**
     * 单张图片最大字节数（默认 20MB）
     */
    private long maxImageBytes = 20L * 1024 * 1024;

    /**
     * 单个视频最大字节数（默认 100MB）
     */
    private long maxVideoBytes = 100L * 1024 * 1024;

    /**
     * Base64 直传解码后最大字节数（默认 15MB）
     */
    private long maxBase64Bytes = 15L * 1024 * 1024;

    /**
     * 未启用对象存储时允许降级为内联 DataURI 的最大图片字节数（默认 4MB）
     */
    private long maxInlineImageBytes = 4L * 1024 * 1024;

    /**
     * 允许的业务分类默认白名单
     */
    private Set<String> allowedCategories = new LinkedHashSet<>(Set.of(
            "storyboard", "video", "casting", "cover", "product", "talent", "scene"));
}
