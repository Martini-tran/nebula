package com.nebula.scribe.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 写作台作者级 AI 与对象存储动态配置实体（对应表 {@code scribe_user_ai_config}）
 * 1. 每位作者最多一条记录，按需覆盖系统默认的文本大模型、AI 生图与对象存储参数
 * 2. 所有敏感凭证（API Key / AccessKey / SecretKey）均以 AES-GCM 密文存储，同时保留脱敏掩码供页面回显
 *
 * @date: 2026-12-27 19:32:00
 * @author xiangqian
 */
@Data
@TableName("scribe_user_ai_config")
public class ScribeUserAiConfig implements Serializable {

    /**
     * 序列化版本号
     */
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 主键ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属作者用户ID（对应 sys_user.id）
     */
    private Long userId;

    /**
     * 是否启用自定义文本大模型：0回退系统默认、1启用自定义
     */
    private Integer llmEnabled;

    /**
     * 文本模型服务商标识：openai / deepseek / custom
     */
    private String llmProvider;

    /**
     * 文本模型 OpenAI 兼容 API 根地址
     */
    private String llmBaseUrl;

    /**
     * 文本模型 API Key（AES-GCM 密文）
     */
    private String llmApiKeyEnc;

    /**
     * 文本模型 API Key 脱敏掩码
     */
    private String llmApiKeyMask;

    /**
     * 文本模型名称
     */
    private String llmModel;

    /**
     * 默认采样温度（0.0~2.0）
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
     * 是否启用自定义 AI 生图引擎：0回退系统默认、1启用自定义
     */
    private Integer imageEnabled;

    /**
     * 生图服务商标识：rova / openai / custom
     */
    private String imageProvider;

    /**
     * 生图 API 根地址（兼容 /v1/images/generations 与 /v1/images/edits）
     */
    private String imageBaseUrl;

    /**
     * 生图 API Key（AES-GCM 密文）
     */
    private String imageApiKeyEnc;

    /**
     * 生图 API Key 脱敏掩码
     */
    private String imageApiKeyMask;

    /**
     * 生图模型名称（留空则由上游选择默认模型）
     */
    private String imageModel;

    /**
     * 默认生图像素尺寸（如 1024x1792）
     */
    private String imageDefaultSize;

    /**
     * 生图请求超时毫秒数
     */
    private Integer imageTimeoutMs;

    /**
     * 对象存储模式：system系统默认、qiniu七牛云、s3通用S3
     */
    private String storageMode;

    /**
     * 对象存储上传端点或 S3 Endpoint
     */
    private String storageEndpoint;

    /**
     * 对象存储区域编码（七牛 z0/z1/z2/na0/as0/cn-east-2 或 S3 Region）
     */
    private String storageRegion;

    /**
     * 目标存储桶名称
     */
    private String storageBucket;

    /**
     * 对象存储 AccessKey（AES-GCM 密文）
     */
    private String storageAccessKeyEnc;

    /**
     * 对象存储 AccessKey 脱敏掩码
     */
    private String storageAccessKeyMask;

    /**
     * 对象存储 SecretKey（AES-GCM 密文）
     */
    private String storageSecretKeyEnc;

    /**
     * 对象存储 SecretKey 脱敏掩码
     */
    private String storageSecretKeyMask;

    /**
     * 对象存储公开访问域名（含 http:// 或 https://）
     */
    private String storagePublicDomain;

    /**
     * 对象存储路径前缀（默认 scribe）
     */
    private String storagePathPrefix;

    /**
     * 创建人ID
     */
    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /**
     * 更新人ID
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    /**
     * 更新时间
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /**
     * 逻辑删除：0否 1是
     */
    @TableLogic
    private Integer deleted;

    /**
     * 删除时间
     */
    private LocalDateTime deleteTime;
}
