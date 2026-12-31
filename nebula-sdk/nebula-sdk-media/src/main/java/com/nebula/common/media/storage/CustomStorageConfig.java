package com.nebula.common.media.storage;

/**
 * 用户级自定义对象存储运行时配置
 * 1. 支持 qiniu（七牛云 Kodo）与 s3（腾讯云 COS / 阿里云 OSS / Cloudflare R2 / 自建 MinIO）覆盖默认存储
 * 2. 仅在内存中短期传递，严禁序列化返回前端或写入日志
 *
 * @param mode         存储模式：qiniu / s3
 * @param endpoint     上传端点或 S3 Endpoint
 * @param region       区域编码
 * @param bucket       存储桶名
 * @param accessKey    明文 AccessKey
 * @param secretKey    明文 SecretKey
 * @param publicDomain 公开访问加速域名
 * @param pathPrefix   对象路径前缀
 * @date: 2026-12-31 09:56:00
 * @author xiangqian
 */
public record CustomStorageConfig(
        /**
         * 存储模式：qiniu / s3
         */
        String mode,
        /**
         * 上传端点或 S3 Endpoint
         */
        String endpoint,
        /**
         * 区域编码
         */
        String region,
        /**
         * 存储桶名
         */
        String bucket,
        /**
         * 明文 AccessKey
         */
        String accessKey,
        /**
         * 明文 SecretKey
         */
        String secretKey,
        /**
         * 公开访问加速域名
         */
        String publicDomain,
        /**
         * 对象路径前缀
         */
        String pathPrefix
) {
}
