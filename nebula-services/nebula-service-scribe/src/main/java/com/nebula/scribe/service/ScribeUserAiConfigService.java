package com.nebula.scribe.service;

import com.nebula.scribe.dto.ScribeAiSettingsSaveRequest;
import com.nebula.scribe.dto.ScribeAiSettingsTestRequest;
import com.nebula.scribe.vo.ScribeAiSettingsVO;
import com.nebula.scribe.vo.ScribeAiTestResultVO;

/**
 * 写作台作者级 BYOK AI 与对象存储配置服务接口
 * 1. 负责当前登录作者的模型、生图与对象存储参数的加密落库、脱敏读取、重置与实时连通性测试
 * 2. 为底层文本模型网关、生图网关与媒体存储服务提供按用户动态解析的运行时配置（未配自动回退系统默认）
 *
 * @date: 2026-12-27 19:32:00
 * @author xiangqian
 */
public interface ScribeUserAiConfigService {

    /**
     * 查询当前登录作者的 AI 与对象存储配置（含系统默认摘要）
     *
     * @return 配置视图
     */
    ScribeAiSettingsVO getMine();

    /**
     * 保存或更新当前登录作者的 AI 与对象存储配置
     *
     * @param req 保存请求
     * @return 保存后的脱敏配置视图
     */
    ScribeAiSettingsVO saveMine(ScribeAiSettingsSaveRequest req);

    /**
     * 重置当前登录作者的指定模块（或全部）配置以恢复系统默认
     *
     * @param section 重置范围：all / llm / image / storage
     * @return 重置后的配置视图
     */
    ScribeAiSettingsVO resetMine(String section);

    /**
     * 测试指定模块的连通性（支持未保存的表单参数即时探测）
     *
     * @param req 测试请求
     * @return 测试结果视图
     */
    ScribeAiTestResultVO testConnection(ScribeAiSettingsTestRequest req);

    /**
     * 解析指定作者当前生效的自定义文本大模型配置（未启用自定义或密钥不完整时返回 null，交由调用方回退系统默认）
     *
     * @param userId 作者用户ID
     * @return 解密后的自定义文本大模型配置或 null
     */
    ResolvedLlmConfig resolveCustomLlm(Long userId);

    /**
     * 解析指定作者当前生效的自定义 AI 生图配置（未启用自定义或密钥不完整时返回 null，交由调用方回退系统默认）
     *
     * @param userId 作者用户ID
     * @return 解密后的自定义生图配置或 null
     */
    ResolvedImageConfig resolveCustomImage(Long userId);

    /**
     * 解析指定作者当前生效的自定义对象存储配置（系统默认模式或凭证不完整时返回 null）
     *
     * @param userId 作者用户ID
     * @return 解密后的自定义对象存储配置或 null
     */
    ResolvedStorageConfig resolveCustomStorage(Long userId);

    /**
     * 解密后的作者自定义文本大模型运行时配置
     * 1. 仅在内存中短期传递，严禁序列化返回前端或打印到日志
     *
     * @param provider    服务商标识
     * @param baseUrl     API 根地址
     * @param apiKey      解密后的明文 API Key
     * @param model       模型名称
     * @param temperature 默认采样温度
     * @param maxTokens   默认最大输出 Token 数
     * @param timeoutMs   请求超时毫秒数
     * @date: 2026-12-27 19:32:00
     * @author xiangqian
     */
    record ResolvedLlmConfig(
            /**
             * 服务商标识
             */
            String provider,
            /**
             * API 根地址
             */
            String baseUrl,
            /**
             * 解密后的明文 API Key
             */
            String apiKey,
            /**
             * 模型名称
             */
            String model,
            /**
             * 默认采样温度
             */
            Double temperature,
            /**
             * 默认最大输出 Token 数
             */
            Integer maxTokens,
            /**
             * 请求超时毫秒数
             */
            Integer timeoutMs
    ) {
    }

    /**
     * 解密后的作者自定义 AI 生图运行时配置
     * 1. 仅在内存中短期传递，严禁序列化返回前端或打印到日志
     *
     * @param provider    服务商标识
     * @param baseUrl     生图 API 根地址
     * @param apiKey      解密后的明文 API Key
     * @param model       模型名称（可为空）
     * @param defaultSize 默认像素尺寸
     * @param timeoutMs   请求超时毫秒数
     * @date: 2026-12-27 19:32:00
     * @author xiangqian
     */
    record ResolvedImageConfig(
            /**
             * 服务商标识
             */
            String provider,
            /**
             * 生图 API 根地址
             */
            String baseUrl,
            /**
             * 解密后的明文 API Key
             */
            String apiKey,
            /**
             * 模型名称（可为空）
             */
            String model,
            /**
             * 默认像素尺寸
             */
            String defaultSize,
            /**
             * 请求超时毫秒数
             */
            Integer timeoutMs
    ) {
    }

    /**
     * 解密后的作者自定义对象存储运行时配置
     * 1. 支持 qiniu（七牛云 Kodo）与 s3（腾讯云 COS / 阿里云 OSS / Cloudflare R2 / 自建 MinIO）
     *
     * @param mode         存储模式：qiniu / s3
     * @param endpoint     上传端点或 S3 Endpoint
     * @param region       区域编码
     * @param bucket       存储桶名
     * @param accessKey    解密后的 AccessKey
     * @param secretKey    解密后的 SecretKey
     * @param publicDomain 公开访问加速域名
     * @param pathPrefix   对象路径前缀
     * @date: 2026-12-27 19:32:00
     * @author xiangqian
     */
    record ResolvedStorageConfig(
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
             * 解密后的 AccessKey
             */
            String accessKey,
            /**
             * 解密后的 SecretKey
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
}
