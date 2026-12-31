package com.nebula.common.media.image;

/**
 * 用户级自定义 AI 生图配置解析扩展点（BYOK SPI）
 * 1. 允许业务模块按用户动态解析个人生图接口配置，覆盖平台默认生图参数
 * 2. 未启用或配置不完整时返回 null，由 {@link OpenAiCompatibleImageGateway} 自动回退默认配置
 *
 * @date: 2026-12-31 09:56:00
 * @author xiangqian
 */
@FunctionalInterface
public interface CustomImageConfigResolver {

    /**
     * 解析指定用户当前生效的自定义生图配置
     *
     * @param userId 用户主键ID
     * @return 自定义生图配置；未启用或无效时返回 null
     */
    CustomImageConfig resolve(Long userId);
}
