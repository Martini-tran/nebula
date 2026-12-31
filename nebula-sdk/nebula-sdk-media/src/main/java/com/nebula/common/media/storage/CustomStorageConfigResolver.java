package com.nebula.common.media.storage;

/**
 * 用户级自定义对象存储配置解析扩展点（BYOK SPI）
 * 1. 允许业务模块按用户动态解析个人七牛云或 S3 配置，覆盖平台默认 MinIO
 * 2. 未启用或未配置完整凭证时返回 null，由 {@link MediaStorageService} 自动回退默认 MinIO
 *
 * @date: 2026-12-31 09:56:00
 * @author xiangqian
 */
@FunctionalInterface
public interface CustomStorageConfigResolver {

    /**
     * 解析指定用户当前生效的自定义对象存储配置
     *
     * @param userId 用户主键ID
     * @return 自定义存储配置；未启用或无效时返回 null
     */
    CustomStorageConfig resolve(Long userId);
}
