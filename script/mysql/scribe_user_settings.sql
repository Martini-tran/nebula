-- ============================================================================
-- 写作台作者级 BYOK AI 模型与对象存储动态配置表
-- 可重复执行（CREATE TABLE IF NOT EXISTS），支持按用户独立配置并自动回退系统默认
-- ============================================================================

CREATE TABLE IF NOT EXISTS `scribe_user_ai_config` (
  `id`                      bigint        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `user_id`                 bigint        NOT NULL COMMENT '作者用户ID（对应 sys_user.id，全局唯一）',
  `llm_enabled`             tinyint(1)    NOT NULL DEFAULT 0 COMMENT '是否启用自定义文本大模型：0回退系统默认 1启用自定义',
  `llm_provider`            varchar(32)   NULL DEFAULT NULL COMMENT '文本模型服务商标识：openai / deepseek / custom',
  `llm_base_url`            varchar(256)  NULL DEFAULT NULL COMMENT '文本模型 OpenAI 兼容接口根地址',
  `llm_api_key_enc`         varchar(512)  NULL DEFAULT NULL COMMENT '文本模型 API Key（AES-GCM 密文）',
  `llm_api_key_mask`        varchar(64)   NULL DEFAULT NULL COMMENT '文本模型 API Key 脱敏展示串',
  `llm_model`               varchar(128)  NULL DEFAULT NULL COMMENT '文本模型名称（如 gpt-6.2-sol / deepseek-chat）',
  `llm_temperature`         double        NULL DEFAULT NULL COMMENT '默认采样温度（0.0~2.0）',
  `llm_max_tokens`          int           NULL DEFAULT NULL COMMENT '默认最大输出 Token 数',
  `llm_timeout_ms`          int           NULL DEFAULT NULL COMMENT '文本模型请求超时毫秒数',
  `image_enabled`           tinyint(1)    NOT NULL DEFAULT 0 COMMENT '是否启用自定义 AI 生图引擎：0回退系统默认 1启用自定义',
  `image_provider`          varchar(32)   NULL DEFAULT NULL COMMENT '生图服务商标识：rova / openai / custom',
  `image_base_url`          varchar(256)  NULL DEFAULT NULL COMMENT '生图 OpenAI /v1/images 兼容接口根地址',
  `image_api_key_enc`       varchar(512)  NULL DEFAULT NULL COMMENT '生图 API Key（AES-GCM 密文）',
  `image_api_key_mask`      varchar(64)   NULL DEFAULT NULL COMMENT '生图 API Key 脱敏展示串',
  `image_model`             varchar(128)  NULL DEFAULT NULL COMMENT '生图模型名（留空由上游使用默认模型）',
  `image_default_size`      varchar(32)   NULL DEFAULT NULL COMMENT '默认生图像素尺寸（如 1024x1792）',
  `image_timeout_ms`        int           NULL DEFAULT NULL COMMENT '生图请求超时毫秒数',
  `storage_mode`            varchar(24)   NOT NULL DEFAULT 'system' COMMENT '对象存储模式：system系统默认 / qiniu七牛云 / s3通用S3',
  `storage_endpoint`        varchar(256)  NULL DEFAULT NULL COMMENT '对象存储上传端点或 S3 Endpoint',
  `storage_region`          varchar(64)   NULL DEFAULT NULL COMMENT '对象存储区域编码（七牛 z0/z1/z2/na0/as0/cn-east-2 或 S3 Region）',
  `storage_bucket`          varchar(128)  NULL DEFAULT NULL COMMENT '目标存储桶名称',
  `storage_access_key_enc`  varchar(512)  NULL DEFAULT NULL COMMENT '对象存储 AccessKey（AES-GCM 密文）',
  `storage_access_key_mask` varchar(64)   NULL DEFAULT NULL COMMENT '对象存储 AccessKey 脱敏展示串',
  `storage_secret_key_enc`  varchar(512)  NULL DEFAULT NULL COMMENT '对象存储 SecretKey（AES-GCM 密文）',
  `storage_secret_key_mask` varchar(64)   NULL DEFAULT NULL COMMENT '对象存储 SecretKey 脱敏展示串',
  `storage_public_domain`   varchar(256)  NULL DEFAULT NULL COMMENT '公开访问加速域名（含 http:// 或 https://）',
  `storage_path_prefix`     varchar(128)  NULL DEFAULT NULL COMMENT '对象路径前缀（默认 scribe）',
  `create_by`               bigint        NULL DEFAULT NULL COMMENT '创建人ID',
  `create_time`             datetime      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by`               bigint        NULL DEFAULT NULL COMMENT '更新人ID',
  `update_time`             datetime      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`                 tinyint(4)    NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
  `delete_time`             datetime      NULL DEFAULT NULL COMMENT '删除时间',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_scribe_user_ai_cfg_user` (`user_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='写作台作者级 AI 与对象存储配置表';
