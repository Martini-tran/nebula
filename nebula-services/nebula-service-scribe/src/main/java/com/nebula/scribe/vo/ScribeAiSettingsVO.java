package com.nebula.scribe.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 写作台作者级 AI 与对象存储配置视图
 * 1. 返回当前作者自定义的脱敏配置，绝不下发任何明文密钥
 * 2. 附带系统默认配置就绪摘要，便于前端清晰标示当前实际生效来源（作者自定义 / 系统默认）
 *
 * @date: 2026-12-27 19:32:00
 * @author xiangqian
 */
@Data
public class ScribeAiSettingsVO {

    /**
     * 是否启用自定义文本大模型
     */
    private boolean llmEnabled;

    /**
     * 文本模型服务商标识
     */
    private String llmProvider;

    /**
     * 文本模型 API 根地址
     */
    private String llmBaseUrl;

    /**
     * 是否已保存自定义文本模型 API Key
     */
    private boolean llmHasApiKey;

    /**
     * 文本模型 API Key 脱敏掩码
     */
    private String llmApiKeyMask;

    /**
     * 文本模型名称
     */
    private String llmModel;

    /**
     * 默认采样温度
     */
    private Double llmTemperature;

    /**
     * 默认最大输出 Token 数
     */
    private Integer llmMaxTokens;

    /**
     * 文本模型请求超时毫秒数
     */
    private Integer llmTimeoutMs;

    /**
     * 当前文本大模型实际生效来源：custom / system / none
     */
    private String llmEffectiveSource;

    /**
     * 是否启用自定义 AI 生图引擎
     */
    private boolean imageEnabled;

    /**
     * 生图服务商标识
     */
    private String imageProvider;

    /**
     * 生图 API 根地址
     */
    private String imageBaseUrl;

    /**
     * 是否已保存自定义生图 API Key
     */
    private boolean imageHasApiKey;

    /**
     * 生图 API Key 脱敏掩码
     */
    private String imageApiKeyMask;

    /**
     * 生图模型名称
     */
    private String imageModel;

    /**
     * 默认生图像素尺寸
     */
    private String imageDefaultSize;

    /**
     * 生图请求超时毫秒数
     */
    private Integer imageTimeoutMs;

    /**
     * 当前 AI 生图实际生效来源：custom / system / none
     */
    private String imageEffectiveSource;

    /**
     * 对象存储模式：system / qiniu / s3
     */
    private String storageMode;

    /**
     * 对象存储上传端点或 S3 Endpoint
     */
    private String storageEndpoint;

    /**
     * 对象存储区域编码
     */
    private String storageRegion;

    /**
     * 存储桶名称
     */
    private String storageBucket;

    /**
     * 是否已保存 AccessKey
     */
    private boolean storageHasAccessKey;

    /**
     * AccessKey 脱敏掩码
     */
    private String storageAccessKeyMask;

    /**
     * 是否已保存 SecretKey
     */
    private boolean storageHasSecretKey;

    /**
     * SecretKey 脱敏掩码
     */
    private String storageSecretKeyMask;

    /**
     * 公开访问加速域名
     */
    private String storagePublicDomain;

    /**
     * 对象路径前缀
     */
    private String storagePathPrefix;

    /**
     * 当前对象存储实际生效来源：qiniu / s3 / system / inline
     */
    private String storageEffectiveSource;

    /**
     * 系统默认配置脱敏摘要
     */
    private SystemDefaultsVO systemDefaults;

    /**
     * 最近更新时间
     */
    private LocalDateTime updateTime;

    /**
     * 系统级默认配置脱敏摘要视图
     * 1. 告知作者回退系统默认时具体将使用的模型与存储服务
     *
     * @date: 2026-12-27 19:32:00
     * @author xiangqian
     */
    @Data
    public static class SystemDefaultsVO {

        /**
         * 系统默认文本大模型是否可用
         */
        private boolean llmAvailable;

        /**
         * 系统默认文本模型服务商
         */
        private String llmProvider;

        /**
         * 系统默认文本模型接口地址
         */
        private String llmBaseUrl;

        /**
         * 系统默认文本模型名称
         */
        private String llmModel;

        /**
         * 系统默认 AI 生图是否可用
         */
        private boolean imageAvailable;

        /**
         * 系统默认生图服务商
         */
        private String imageProvider;

        /**
         * 系统默认生图接口地址
         */
        private String imageBaseUrl;

        /**
         * 系统默认生图像素尺寸
         */
        private String imageDefaultSize;

        /**
         * 系统默认 MinIO 对象存储是否启用
         */
        private boolean storageAvailable;

        /**
         * 系统默认存储桶名称
         */
        private String storageBucket;
    }
}
