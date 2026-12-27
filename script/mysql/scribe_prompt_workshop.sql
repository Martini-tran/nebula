-- ============================================================================
-- Nebula Scribe 提示词工坊（分类、版本快照、反馈归因与 AI 持续优化）建表脚本
-- 说明：完全零侵入扩展共享表 ai_prompt，不改动平台原有表结构，可重复执行
-- ============================================================================

CREATE TABLE IF NOT EXISTS `scribe_prompt_meta` (
  `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `prompt_code`     VARCHAR(64)  NOT NULL COMMENT '提示词编码（关联 ai_prompt.prompt_code）',
  `stage`           VARCHAR(32)  NOT NULL DEFAULT 'general' COMMENT '创作阶段：writing/casting/storyboard/video/review/cover/memory/general',
  `style`           VARCHAR(32)  NOT NULL DEFAULT 'general' COMMENT '适配画风：general/cinematic_ancient/modern_urban/cyber_noir/anime/realistic',
  `model_family`    VARCHAR(32)  NOT NULL DEFAULT 'general' COMMENT '适配模型：general/llm/gemini_image/flux/kling/seedance',
  `scope`           VARCHAR(24)  NOT NULL DEFAULT 'platform' COMMENT '作用域：platform/author/work',
  `owner_user_id`   BIGINT       DEFAULT NULL COMMENT '归属作者ID（scope 为 author/work 时使用）',
  `work_id`         BIGINT       DEFAULT NULL COMMENT '归属作品ID（scope 为 work 时使用）',
  `tags`            TEXT         DEFAULT NULL COMMENT '分类标签 JSON 字符串数组',
  `negative_prompt` TEXT         DEFAULT NULL COMMENT '生图/生视频默认负向排除词',
  `status`          VARCHAR(24)  NOT NULL DEFAULT 'active' COMMENT '模板状态：draft/active/archived',
  `active_version`  INT          NOT NULL DEFAULT 1 COMMENT '当前生效版本号',
  `adopted_count`   INT          NOT NULL DEFAULT 0 COMMENT '累计采纳/选定主图次数',
  `rejected_count`  INT          NOT NULL DEFAULT 0 COMMENT '累计淘汰/重抽次数',
  `refine_count`    INT          NOT NULL DEFAULT 0 COMMENT '累计触发精修改图次数',
  `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_scribe_prompt_meta_code` (`prompt_code`),
  KEY `idx_scribe_prompt_meta_filter` (`stage`, `style`, `model_family`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='写作台提示词多维分类与指标扩展表';

CREATE TABLE IF NOT EXISTS `scribe_prompt_version` (
  `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `prompt_code`     VARCHAR(64)  NOT NULL COMMENT '提示词编码',
  `version_no`      INT          NOT NULL COMMENT '递增版本号（从 1 开始）',
  `name`            VARCHAR(128) NOT NULL COMMENT '提示词中文名称快照',
  `role`            VARCHAR(24)  NOT NULL DEFAULT 'user' COMMENT '消息角色：system/user/assistant',
  `content`         MEDIUMTEXT   NOT NULL COMMENT '提示词正文模板快照',
  `negative_prompt` TEXT         DEFAULT NULL COMMENT '推荐负向词快照',
  `variables`       TEXT         DEFAULT NULL COMMENT '变量声明 JSON 数组快照',
  `remark`          VARCHAR(512) DEFAULT NULL COMMENT '备注说明快照',
  `change_log`      VARCHAR(512) DEFAULT NULL COMMENT '本次版本变更说明或 AI 优化理由',
  `origin`          VARCHAR(24)  NOT NULL DEFAULT 'manual' COMMENT '来源：manual/mcp/ai_optimize/rollback/distill',
  `status`          VARCHAR(24)  NOT NULL DEFAULT 'active' COMMENT '版本状态：draft/active/archived',
  `operator_id`     BIGINT       DEFAULT NULL COMMENT '操作人用户ID',
  `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_scribe_prompt_ver` (`prompt_code`, `version_no`),
  KEY `idx_scribe_prompt_ver_code_status` (`prompt_code`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='写作台提示词不可变版本历史表';

CREATE TABLE IF NOT EXISTS `scribe_prompt_feedback` (
  `id`            BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `prompt_code`   VARCHAR(64)   NOT NULL COMMENT '提示词编码',
  `version_no`    INT           DEFAULT NULL COMMENT '关联版本号',
  `feedback_type` VARCHAR(24)   NOT NULL COMMENT '反馈类型：adopted/rejected/refine_issue/manual_note',
  `issue_tag`     VARCHAR(64)   DEFAULT NULL COMMENT '缺陷分类标签：hands_anatomy/face_consistency/lighting/composition/text_artifact/style_drift/other',
  `feedback_text` VARCHAR(1000) DEFAULT NULL COMMENT '具体精修指令或评审反馈文本',
  `work_id`       BIGINT        DEFAULT NULL COMMENT '关联作品ID',
  `user_id`       BIGINT        DEFAULT NULL COMMENT '反馈人用户ID',
  `create_time`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_scribe_prompt_fb_code_time` (`prompt_code`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='写作台提示词采纳与精修缺陷反馈表';
