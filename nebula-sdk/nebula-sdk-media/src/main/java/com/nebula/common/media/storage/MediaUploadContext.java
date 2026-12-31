package com.nebula.common.media.storage;

import java.util.Set;

/**
 * 媒体上传业务上下文参数
 * 1. 传递业务命名空间、用户归属、作用域主键（如作品ID或带货项目ID）及分类白名单
 * 2. 解耦公共媒体存储引擎与具体业务域命名，保证对象路径隔离清晰
 *
 * @param namespace         业务命名空间前缀（如 scribe / commerce）
 * @param userId            归属用户ID（可为空，落盘为 anon）
 * @param scopeId           业务作用域主键ID（如作品ID/项目ID，可为空，落盘为 shared）
 * @param category          业务分类（如 storyboard / video / casting / product / cover）
 * @param expectedKind      期望媒体大类（image / video，可为空自动识别）
 * @param allowedCategories 允许的分类白名单（可为空，使用默认白名单）
 * @date: 2026-12-31 09:56:00
 * @author xiangqian
 */
public record MediaUploadContext(
        /**
         * 业务命名空间前缀（如 scribe / commerce）
         */
        String namespace,
        /**
         * 归属用户ID
         */
        Long userId,
        /**
         * 业务作用域主键ID（如作品ID或项目ID）
         */
        Long scopeId,
        /**
         * 业务分类
         */
        String category,
        /**
         * 期望媒体大类（image / video）
         */
        String expectedKind,
        /**
         * 允许的分类白名单
         */
        Set<String> allowedCategories
) {

    /**
     * 快速构造常规上传上下文（自动识别媒体大类并使用默认分类白名单）
     *
     * @param namespace 业务命名空间
     * @param userId    归属用户ID
     * @param scopeId   业务作用域主键ID
     * @param category  业务分类
     * @return 上传上下文实例
     */
    public static MediaUploadContext of(String namespace, Long userId, Long scopeId, String category) {
        return new MediaUploadContext(namespace, userId, scopeId, category, null, null);
    }

    /**
     * 快速构造带媒体大类校验的上传上下文
     *
     * @param namespace    业务命名空间
     * @param userId       归属用户ID
     * @param scopeId      业务作用域主键ID
     * @param category     业务分类
     * @param expectedKind 期望媒体大类（image / video）
     * @return 上传上下文实例
     */
    public static MediaUploadContext of(String namespace, Long userId, Long scopeId, String category, String expectedKind) {
        return new MediaUploadContext(namespace, userId, scopeId, category, expectedKind, null);
    }
}
