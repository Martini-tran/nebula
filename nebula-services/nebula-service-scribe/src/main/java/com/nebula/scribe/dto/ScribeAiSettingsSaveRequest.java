package com.nebula.scribe.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 保存写作台作者级 AI 与对象存储配置请求
 * 1. 所有密钥字段留空时表示保留已保存的旧密钥，显式传 {@code clear* = true} 才清空
 * 2. 允许只启用文本模型、只启用生图或只启用对象存储，未启用项自动回退系统默认配置
 *
 * @date: 2026-12-27 19:32:00
 * @author xiangqian
 */
@Data
public class ScribeAiSettingsSaveRequest {

    /**
     * 是否启用自定义文本大模型
     */
    private Boolean llmEnabled;

    /**
     * 文本模型服务商标识（openai / deepseek / custom）
     */
    @Size(max = 32, message = "文本模型服务商长度不能超过 32 字")
    private String llmProvider;

    /**
     * 文本模型 API 根地址
     */
    @Size(max = 256, message = "文本模型 API 地址长度不能超过 256 字")
    private String llmBaseUrl;

    /**
     * 文本模型新 API Key（留空表示保留原密钥）
     */
    @Size(max = 256, message = "文本模型 API Key 长度不能超过 256 字")
    private String llmApiKey;

    /**
     * 是否清空已保存的文本模型 API Key
     */
    private Boolean clearLlmApiKey;

    /**
     * 文本模型名称
     */
    @Size(max = 128, message = "文本模型名称长度不能超过 128 字")
    private String llmModel;

    /**
     * 默认采样温度（0.0~2.0）
     */
    @DecimalMin(value = "0.0", message = "采样温度不能小于 0")
    @DecimalMax(value = "2.0", message = "采样温度不能大于 2")
    private Double llmTemperature;

    /**
     * 默认最大输出 Token 数
     */
    @Min(value = 128, message = "最大输出 Token 不能小于 128")
    @Max(value = 65536, message = "最大输出 Token 不能超过 65536")
    private Integer llmMaxTokens;

    /**
     * 文本模型请求超时毫秒数
     */
    @Min(value = 5000, message = "超时时间不能小于 5000ms")
    @Max(value = 300000, message = "超时时间不能超过 300000ms")
    private Integer llmTimeoutMs;

    /**
     * 是否启用自定义 AI 生图引擎
     */
    private Boolean imageEnabled;

    /**
     * 生图服务商标识（rova / openai / custom）
     */
    @Size(max = 32, message = "生图服务商长度不能超过 32 字")
    private String imageProvider;

    /**
     * 生图 API 根地址
     */
    @Size(max = 256, message = "生图 API 地址长度不能超过 256 字")
    private String imageBaseUrl;

    /**
     * 生图新 API Key（留空表示保留原密钥）
     */
    @Size(max = 256, message = "生图 API Key 长度不能超过 256 字")
    private String imageApiKey;

    /**
     * 是否清空已保存的生图 API Key
     */
    private Boolean clearImageApiKey;

    /**
     * 生图模型名称（可留空）
     */
    @Size(max = 128, message = "生图模型名称长度不能超过 128 字")
    private String imageModel;

    /**
     * 默认生图像素尺寸（如 1024x1792）
     */
    @Size(max = 32, message = "默认生图尺寸长度不能超过 32 字")
    private String imageDefaultSize;

    /**
     * 生图请求超时毫秒数
     */
    @Min(value = 10000, message = "生图超时不能小于 10000ms")
    @Max(value = 300000, message = "生图超时不能超过 300000ms")
    private Integer imageTimeoutMs;

    /**
     * 对象存储模式：system / qiniu / s3
     */
    @Size(max = 24, message = "存储模式长度不能超过 24 字")
    private String storageMode;

    /**
     * 对象存储上传端点或 S3 Endpoint
     */
    @Size(max = 256, message = "存储端点地址长度不能超过 256 字")
    private String storageEndpoint;

    /**
     * 对象存储区域编码
     */
    @Size(max = 64, message = "存储区域长度不能超过 64 字")
    private String storageRegion;

    /**
     * 存储桶名称
     */
    @Size(max = 128, message = "存储桶名称长度不能超过 128 字")
    private String storageBucket;

    /**
     * 新 AccessKey（留空表示保留原值）
     */
    @Size(max = 256, message = "AccessKey 长度不能超过 256 字")
    private String storageAccessKey;

    /**
     * 是否清空已保存的 AccessKey
     */
    private Boolean clearStorageAccessKey;

    /**
     * 新 SecretKey（留空表示保留原值）
     */
    @Size(max = 256, message = "SecretKey 长度不能超过 256 字")
    private String storageSecretKey;

    /**
     * 是否清空已保存的 SecretKey
     */
    private Boolean clearStorageSecretKey;

    /**
     * 公开访问域名（含协议）
     */
    @Size(max = 256, message = "公开访问域名长度不能超过 256 字")
    private String storagePublicDomain;

    /**
     * 对象路径前缀
     */
    @Size(max = 128, message = "路径前缀长度不能超过 128 字")
    private String storagePathPrefix;
}
