-- ============================================================================
-- Nebula Commerce 电商带货视频独立模块核心建表脚本（前缀 ecom_*）
-- 与 nebula-service-scribe 完全物理隔离，账号复用 sys_user，模板/技能复用 ai_prompt / ai_skill
-- 可重复执行（CREATE TABLE IF NOT EXISTS）
-- ============================================================================

-- 1. 品牌与视觉规范表
CREATE TABLE IF NOT EXISTS `ecom_brand` (
  `id`                    BIGINT        NOT NULL AUTO_INCREMENT COMMENT '品牌ID',
  `user_id`               BIGINT        NOT NULL COMMENT '归属用户ID（sys_user.id）',
  `name`                  VARCHAR(128)  NOT NULL COMMENT '品牌名称',
  `industry_category`     VARCHAR(64)   NOT NULL DEFAULT 'general' COMMENT '行业类目：beauty/fashion/digital_3c/food/home/health/general',
  `style_bible_json`      TEXT          DEFAULT NULL COMMENT '品牌视觉圣经 JSON（aspectRatio/stylePrompt/colorPalette/negativePrompt）',
  `brand_banned_words`    TEXT          DEFAULT NULL COMMENT '品牌自定义禁用词 JSON 数组',
  `brand_mandatory_claims` TEXT         DEFAULT NULL COMMENT '品牌必提卖点或背书 JSON 数组',
  `status`                VARCHAR(24)   NOT NULL DEFAULT 'active' COMMENT '状态：active/archived',
  `deleted`               TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '逻辑删除：0=正常 1=删除',
  `create_time`           DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`           DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_ecom_brand_user` (`user_id`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='电商带货品牌规范表';

-- 2. 商品 SPU/SKU 核心表
CREATE TABLE IF NOT EXISTS `ecom_product` (
  `id`                  BIGINT        NOT NULL AUTO_INCREMENT COMMENT '商品ID',
  `user_id`             BIGINT        NOT NULL COMMENT '归属用户ID',
  `brand_id`            BIGINT        DEFAULT NULL COMMENT '关联品牌ID',
  `sku_code`            VARCHAR(64)   DEFAULT NULL COMMENT '商家 SKU 编码',
  `name`                VARCHAR(200)  NOT NULL COMMENT '商品名称',
  `category`            VARCHAR(64)   NOT NULL DEFAULT 'general' COMMENT '商品类目：beauty/fashion/digital_3c/food/home/health/general',
  `target_audience`     VARCHAR(255)  DEFAULT NULL COMMENT '目标人群画像',
  `pain_points_json`    TEXT          DEFAULT NULL COMMENT '核心痛点 JSON 数组',
  `selling_points_json` TEXT          DEFAULT NULL COMMENT '核心卖点 JSON 数组（title/proof/visualHint）',
  `price_offer`         VARCHAR(255)  DEFAULT NULL COMMENT '价格锚点、赠品与限时促销机制',
  `specs_json`          TEXT          DEFAULT NULL COMMENT '物理规格 JSON（尺寸/容量/材质/颜色，防 AI 脑补变形）',
  `primary_asset_id`    BIGINT        DEFAULT NULL COMMENT '主锁形参考图 ID（ecom_product_asset.id）',
  `primary_image_url`   VARCHAR(512)  DEFAULT NULL COMMENT '主锁形参考图直链冗余（MinIO）',
  `status`              VARCHAR(24)   NOT NULL DEFAULT 'active' COMMENT '状态：draft/active/archived',
  `deleted`             TINYINT(1)    NOT NULL DEFAULT 0,
  `create_time`         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_ecom_product_user` (`user_id`, `category`, `deleted`),
  KEY `idx_ecom_product_brand` (`brand_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='电商带货商品核心表';

-- 3. 商品多视角实拍资产表（锁形核心）
CREATE TABLE IF NOT EXISTS `ecom_product_asset` (
  `id`           BIGINT        NOT NULL AUTO_INCREMENT COMMENT '资产ID',
  `user_id`      BIGINT        NOT NULL COMMENT '归属用户ID',
  `product_id`   BIGINT        NOT NULL COMMENT '所属商品ID',
  `asset_role`   VARCHAR(32)   NOT NULL DEFAULT 'white_bg_front' COMMENT '视角角色：white_bg_front/transparent_png/side_angle/detail_texture/packaging/usage_ref',
  `label`        VARCHAR(128)  DEFAULT NULL COMMENT '资产标签说明',
  `image_url`    VARCHAR(512)  NOT NULL COMMENT '图片永久直链（MinIO）',
  `is_primary`   TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '是否主锁形参考图：0=否 1=是',
  `width`        INT           DEFAULT NULL COMMENT '图片宽度',
  `height`       INT           DEFAULT NULL COMMENT '图片高度',
  `meta_json`    TEXT          DEFAULT NULL COMMENT '扩展元数据 JSON（主色调/主体边界框等）',
  `deleted`      TINYINT(1)    NOT NULL DEFAULT 0,
  `create_time`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_ecom_asset_product` (`product_id`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商品多视角实拍与锁形参考图资产表';

-- 4. 带货达人 / 模特资产表
CREATE TABLE IF NOT EXISTS `ecom_talent` (
  `id`                BIGINT        NOT NULL AUTO_INCREMENT COMMENT '达人ID',
  `user_id`           BIGINT        NOT NULL COMMENT '归属用户ID',
  `name`              VARCHAR(128)  NOT NULL COMMENT '达人/模特名称',
  `persona_tag`       VARCHAR(64)   DEFAULT NULL COMMENT '人设标签（成分党专家/闺蜜种草/极客测评/时尚博主）',
  `appearance_prompt` TEXT          DEFAULT NULL COMMENT '外貌与穿搭正向描述词',
  `primary_image_url` VARCHAR(512)  DEFAULT NULL COMMENT '正脸定妆主锚点图（MinIO）',
  `ref_images_json`   TEXT          DEFAULT NULL COMMENT '多视角参考图 JSON 数组',
  `voice_id`          VARCHAR(128)  DEFAULT NULL COMMENT '音色ID或音色名',
  `speaking_rate`     DECIMAL(4,2)  NOT NULL DEFAULT 5.00 COMMENT '默认口播语速（字/秒，电商推荐 4.8~5.5）',
  `tone_style`        VARCHAR(128)  DEFAULT NULL COMMENT '口播情绪与语态风格',
  `status`            VARCHAR(24)   NOT NULL DEFAULT 'draft' COMMENT '状态：draft/locked/archived',
  `deleted`           TINYINT(1)    NOT NULL DEFAULT 0,
  `create_time`       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_ecom_talent_user` (`user_id`, `status`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='电商带货达人与模特定妆资产表';

-- 5. 商业实拍场景空镜库
CREATE TABLE IF NOT EXISTS `ecom_scene` (
  `id`                BIGINT        NOT NULL AUTO_INCREMENT COMMENT '场景ID',
  `user_id`           BIGINT        NOT NULL COMMENT '归属用户ID',
  `name`              VARCHAR(128)  NOT NULL COMMENT '场景名称',
  `scene_type`        VARCHAR(64)   NOT NULL DEFAULT 'studio' COMMENT '场景类型：studio/bathroom/kitchen/desk/bedroom/outdoor/lifestyle',
  `lighting_style`    VARCHAR(128)  DEFAULT NULL COMMENT '布光风格（柔光箱/自然窗光/黄金时刻/高质感冷暖对比）',
  `prompt`            TEXT          DEFAULT NULL COMMENT '场景空镜正向描述词',
  `primary_image_url` VARCHAR(512)  DEFAULT NULL COMMENT '无人空镜基准图（MinIO）',
  `status`            VARCHAR(24)   NOT NULL DEFAULT 'draft' COMMENT '状态：draft/locked/archived',
  `deleted`           TINYINT(1)    NOT NULL DEFAULT 0,
  `create_time`       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_ecom_scene_user` (`user_id`, `scene_type`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='电商带货商业实拍场景空镜库';

-- 6. 爆款带货剧本公式模板表
CREATE TABLE IF NOT EXISTS `ecom_formula_template` (
  `id`                  BIGINT        NOT NULL AUTO_INCREMENT COMMENT '公式模板ID',
  `code`                VARCHAR(64)   NOT NULL COMMENT '公式唯一编码',
  `name`                VARCHAR(128)  NOT NULL COMMENT '公式名称',
  `category`            VARCHAR(64)   NOT NULL DEFAULT 'general' COMMENT '适用类目：general/beauty/fashion/digital_3c/food/home/health',
  `style`               VARCHAR(32)   NOT NULL DEFAULT 'ecom_ugc' COMMENT '视觉风格：ecom_ugc/ecom_tvc/ecom_studio/ecom_unboxing',
  `target_duration_sec` INT           NOT NULL DEFAULT 25 COMMENT '建议总时长（秒）',
  `aspect_ratio`        VARCHAR(16)   NOT NULL DEFAULT '9:16' COMMENT '目标画幅',
  `description`         VARCHAR(512)  DEFAULT NULL COMMENT '公式适用场景与转化逻辑说明',
  `slots_json`          MEDIUMTEXT    NOT NULL COMMENT '标准分镜槽位骨架 JSON 数组',
  `source_type`         VARCHAR(24)   NOT NULL DEFAULT 'builtin' COMMENT '来源：builtin/custom/deconstructed',
  `owner_user_id`       BIGINT        DEFAULT NULL COMMENT '自定义模板归属用户ID（builtin 为 NULL）',
  `usage_count`         INT           NOT NULL DEFAULT 0 COMMENT '累计复用次数',
  `status`              VARCHAR(24)   NOT NULL DEFAULT 'active' COMMENT '状态：active/archived',
  `deleted`             TINYINT(1)    NOT NULL DEFAULT 0,
  `create_time`         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ecom_formula_code` (`code`),
  KEY `idx_ecom_formula_filter` (`category`, `style`, `status`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='电商爆款带货剧本公式模板表';

-- 7. 广告法与平台合规规则表
CREATE TABLE IF NOT EXISTS `ecom_compliance_rule` (
  `id`               BIGINT        NOT NULL AUTO_INCREMENT COMMENT '规则ID',
  `platform`         VARCHAR(32)   NOT NULL DEFAULT 'all' COMMENT '适用平台：all/douyin/xiaohongshu/wechat_channels/tiktok',
  `category`         VARCHAR(64)   NOT NULL DEFAULT 'general' COMMENT '适用类目：general/beauty/food/health/digital_3c',
  `rule_type`        VARCHAR(32)   NOT NULL DEFAULT 'forbidden_word' COMMENT '规则类型：forbidden_word/risk_claim/safe_zone',
  `pattern`          VARCHAR(255)  NOT NULL COMMENT '匹配关键词或正则表达式',
  `severity`         VARCHAR(16)   NOT NULL DEFAULT 'block' COMMENT '级别：block（阻断）/warn（提示）',
  `reason`           VARCHAR(255)  DEFAULT NULL COMMENT '违规原因说明',
  `safe_alternative` VARCHAR(255)  DEFAULT NULL COMMENT '合规替代话术建议',
  `status`           TINYINT(1)    NOT NULL DEFAULT 1 COMMENT '状态：0=停用 1=启用',
  `create_time`      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ecom_compliance_rule` (`platform`, `category`, `rule_type`, `pattern`),
  KEY `idx_ecom_compliance_active` (`status`, `platform`, `category`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='电商广告法违禁词与平台合规规则表';

-- 8. 带货视频项目表
CREATE TABLE IF NOT EXISTS `ecom_project` (
  `id`                  BIGINT        NOT NULL AUTO_INCREMENT COMMENT '项目ID',
  `user_id`             BIGINT        NOT NULL COMMENT '归属用户ID',
  `brand_id`            BIGINT        DEFAULT NULL COMMENT '品牌ID',
  `product_id`          BIGINT        NOT NULL COMMENT '主推商品ID',
  `title`               VARCHAR(200)  NOT NULL COMMENT '项目标题',
  `platform`            VARCHAR(32)   NOT NULL DEFAULT 'douyin' COMMENT '投放平台：douyin/xiaohongshu/wechat_channels/tiktok',
  `aspect_ratio`        VARCHAR(16)   NOT NULL DEFAULT '9:16' COMMENT '目标画幅',
  `target_duration_sec` INT           NOT NULL DEFAULT 25 COMMENT '目标成片时长（秒）',
  `formula_template_id` BIGINT        DEFAULT NULL COMMENT '采用的爆款公式ID',
  `formula_code`        VARCHAR(64)   DEFAULT NULL COMMENT '采用的爆款公式编码冗余',
  `style`               VARCHAR(32)   NOT NULL DEFAULT 'ecom_ugc' COMMENT '视觉风格：ecom_ugc/ecom_tvc/ecom_studio/ecom_unboxing',
  `brief_snapshot_json` TEXT          DEFAULT NULL COMMENT '当前项目锁定的商品卖点/促销机制快照 JSON',
  `compliance_status`   VARCHAR(24)   NOT NULL DEFAULT 'unchecked' COMMENT '合规状态：unchecked/warning/blocked/passed',
  `compliance_report`   TEXT          DEFAULT NULL COMMENT '最近一次合规扫描结果 JSON',
  `cover_image_url`     VARCHAR(512)  DEFAULT NULL COMMENT '成片封面底图（MinIO）',
  `stage`               VARCHAR(24)   NOT NULL DEFAULT 'draft' COMMENT '制片阶段：draft/assets_ready/script_ready/keyframe_ready/video_ready/exported',
  `deleted`             TINYINT(1)    NOT NULL DEFAULT 0,
  `create_time`         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_ecom_project_user` (`user_id`, `stage`, `deleted`),
  KEY `idx_ecom_project_product` (`product_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='电商带货视频项目表';

-- 9. 一拖 N 矩阵裂变批次表（Phase 1 预留结构，Phase 3 批量放量）
CREATE TABLE IF NOT EXISTS `ecom_variant_batch` (
  `id`                 BIGINT        NOT NULL AUTO_INCREMENT COMMENT '变体批次ID',
  `project_id`         BIGINT        NOT NULL COMMENT '所属项目ID',
  `user_id`            BIGINT        NOT NULL COMMENT '归属用户ID',
  `batch_name`         VARCHAR(128)  NOT NULL COMMENT '批次名称',
  `variant_code`       VARCHAR(64)   NOT NULL COMMENT '变体编码（如 V01-HookA-Talent1）',
  `variant_axis_json`  TEXT          DEFAULT NULL COMMENT '裂变维度组合 JSON（hook/talent/offer）',
  `exported_video_url` VARCHAR(512)  DEFAULT NULL COMMENT '导出成片直链（MinIO）',
  `metrics_json`       TEXT          DEFAULT NULL COMMENT '投流表现回填 JSON（3s完播率/CTR/ROI）',
  `status`             VARCHAR(24)   NOT NULL DEFAULT 'draft' COMMENT '状态：draft/generating/ready/exported',
  `deleted`            TINYINT(1)    NOT NULL DEFAULT 0,
  `create_time`        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_ecom_variant_project` (`project_id`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='电商带货一拖N矩阵裂变变体表';

-- 10. 电商分镜表
CREATE TABLE IF NOT EXISTS `ecom_storyboard_shot` (
  `id`                    BIGINT        NOT NULL AUTO_INCREMENT COMMENT '分镜ID',
  `project_id`            BIGINT        NOT NULL COMMENT '所属项目ID',
  `variant_id`            BIGINT        DEFAULT NULL COMMENT '所属裂变变体ID（为空表示主版本）',
  `seq_no`                INT           NOT NULL COMMENT '镜头序号（从 1 开始）',
  `shot_role`             VARCHAR(32)   NOT NULL DEFAULT 'selling_point' COMMENT '镜头职责：hook/pain/reveal/selling_point/proof/lifestyle/cta',
  `duration_sec`          DECIMAL(4,1)  NOT NULL DEFAULT 4.0 COMMENT '单镜时长（秒，建议 2.5~5.0）',
  `shot_size`             VARCHAR(32)   NOT NULL DEFAULT 'medium_close' COMMENT '景别：extreme_closeup/closeup/medium_close/medium/full/wide',
  `camera_angle`          VARCHAR(32)   NOT NULL DEFAULT 'eye' COMMENT '机位：eye/high/low/overhead/macro',
  `camera_move`           VARCHAR(32)   NOT NULL DEFAULT 'push_in' COMMENT '运镜：static/push_in/pull_out/orbit_arc/pan/handheld_steady',
  `product_asset_id`      BIGINT        DEFAULT NULL COMMENT '强制锁定的商品参考图ID',
  `talent_id`             BIGINT        DEFAULT NULL COMMENT '出场达人ID',
  `scene_id`              BIGINT        DEFAULT NULL COMMENT '所在场景ID',
  `voiceover_text`        TEXT          DEFAULT NULL COMMENT '口播台词',
  `on_screen_text`        VARCHAR(255)  DEFAULT NULL COMMENT '建议花字/贴片文案（不烧录进AI底图）',
  `visual_action`         TEXT          DEFAULT NULL COMMENT '画面构图与瞬时动作描述',
  `image_prompt`          TEXT          DEFAULT NULL COMMENT '首帧生图提示词',
  `video_prompt`          TEXT          DEFAULT NULL COMMENT '图生视频动静分离运镜提示词',
  `selected_take_id`      BIGINT        DEFAULT NULL COMMENT '当前选定入片 Take ID',
  `selected_image_url`    VARCHAR(512)  DEFAULT NULL COMMENT '选定首帧图直链冗余',
  `selected_video_url`    VARCHAR(512)  DEFAULT NULL COMMENT '选定视频直链冗余',
  `qc_status`             VARCHAR(24)   NOT NULL DEFAULT 'pending' COMMENT '质检状态：pending/keyframe_ready/video_ready/approved/rejected',
  `compliance_flags_json` TEXT          DEFAULT NULL COMMENT '单镜合规命中明细 JSON',
  `deleted`               TINYINT(1)    NOT NULL DEFAULT 0,
  `create_time`           DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`           DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_ecom_shot_project` (`project_id`, `variant_id`, `seq_no`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='电商带货分镜脚本表';

-- 11. 分镜抽卡与成片 Take 池表
CREATE TABLE IF NOT EXISTS `ecom_shot_take` (
  `id`             BIGINT        NOT NULL AUTO_INCREMENT COMMENT 'Take ID',
  `shot_id`        BIGINT        NOT NULL COMMENT '所属分镜ID',
  `project_id`     BIGINT        NOT NULL COMMENT '所属项目ID',
  `take_type`      VARCHAR(16)   NOT NULL DEFAULT 'keyframe' COMMENT '类型：keyframe/video',
  `label`          VARCHAR(128)  DEFAULT NULL COMMENT '版本标签（如 Take 01 · 锁形棚拍）',
  `model_code`     VARCHAR(64)   DEFAULT NULL COMMENT '生成模型标识',
  `prompt_code`    VARCHAR(64)   DEFAULT NULL COMMENT '所用提示词编码',
  `prompt_version` INT           DEFAULT NULL COMMENT '所用提示词版本号',
  `prompt_used`    TEXT          DEFAULT NULL COMMENT '实际执行的完整提示词',
  `image_url`      VARCHAR(512)  DEFAULT NULL COMMENT '首帧图或视频封面直链（MinIO）',
  `video_url`      VARCHAR(512)  DEFAULT NULL COMMENT '动态视频直链（MinIO）',
  `qc_scores_json` TEXT          DEFAULT NULL COMMENT '多模态审图 6 项评分 JSON（productFidelity/logoClarity/colorAccuracy/handAnatomy/faceConsistency/safeZone）',
  `is_selected`    TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '是否选定入片：0=否 1=是',
  `status`         VARCHAR(24)   NOT NULL DEFAULT 'ready' COMMENT '状态：generating/ready/failed',
  `deleted`        TINYINT(1)    NOT NULL DEFAULT 0,
  `create_time`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_ecom_take_shot` (`shot_id`, `take_type`, `deleted`),
  KEY `idx_ecom_take_project` (`project_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='电商分镜首帧与视频 Take 池表';

-- 12. 电商提示词工坊扩展元数据表（零侵入关联共享表 ai_prompt）
CREATE TABLE IF NOT EXISTS `ecom_prompt_meta` (
  `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `prompt_code`     VARCHAR(64)  NOT NULL COMMENT '提示词编码（关联 ai_prompt.prompt_code，约定 ecom.* 前缀）',
  `stage`           VARCHAR(32)  NOT NULL DEFAULT 'general' COMMENT '制作阶段：brief/script/compliance/product_scene/keyframe/video/cover/general',
  `category`        VARCHAR(64)  NOT NULL DEFAULT 'general' COMMENT '行业类目：general/beauty/fashion/digital_3c/food/home/health',
  `style`           VARCHAR(32)  NOT NULL DEFAULT 'general' COMMENT '呈现风格：general/ecom_ugc/ecom_tvc/ecom_studio/ecom_unboxing',
  `model_family`    VARCHAR(32)  NOT NULL DEFAULT 'general' COMMENT '适配模型：general/llm/gemini_image/flux/kling/seedance',
  `scope`           VARCHAR(24)  NOT NULL DEFAULT 'platform' COMMENT '作用域：platform/brand/user',
  `owner_user_id`   BIGINT       DEFAULT NULL COMMENT '归属用户ID',
  `tags`            TEXT         DEFAULT NULL COMMENT '标签 JSON 数组',
  `negative_prompt` TEXT         DEFAULT NULL COMMENT '推荐默认负向排除词',
  `status`          VARCHAR(24)  NOT NULL DEFAULT 'active' COMMENT '状态：draft/active/archived',
  `active_version`  INT          NOT NULL DEFAULT 1 COMMENT '当前生效版本号',
  `adopted_count`   INT          NOT NULL DEFAULT 0 COMMENT '累计采纳次数',
  `rejected_count`  INT          NOT NULL DEFAULT 0 COMMENT '累计淘汰次数',
  `refine_count`    INT          NOT NULL DEFAULT 0 COMMENT '累计精修反馈次数',
  `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ecom_prompt_meta_code` (`prompt_code`),
  KEY `idx_ecom_prompt_meta_filter` (`stage`, `category`, `style`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='电商提示词多维分类与采纳指标扩展表';

-- 13. 电商提示词版本快照表
CREATE TABLE IF NOT EXISTS `ecom_prompt_version` (
  `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `prompt_code`     VARCHAR(64)  NOT NULL COMMENT '提示词编码',
  `version_no`      INT          NOT NULL COMMENT '递增版本号',
  `name`            VARCHAR(128) NOT NULL COMMENT '名称快照',
  `role`            VARCHAR(24)  NOT NULL DEFAULT 'user' COMMENT '角色：system/user/assistant',
  `content`         MEDIUMTEXT   NOT NULL COMMENT '模板正文快照',
  `negative_prompt` TEXT         DEFAULT NULL COMMENT '负向词快照',
  `variables`       TEXT         DEFAULT NULL COMMENT '变量 JSON 快照',
  `change_log`      VARCHAR(512) DEFAULT NULL COMMENT '版本变更说明或 AI 优化理由',
  `origin`          VARCHAR(24)  NOT NULL DEFAULT 'manual' COMMENT '来源：manual/mcp/ai_optimize/rollback',
  `status`          VARCHAR(24)  NOT NULL DEFAULT 'active' COMMENT '状态：draft/active/archived',
  `operator_id`     BIGINT       DEFAULT NULL COMMENT '操作人ID',
  `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ecom_prompt_ver` (`prompt_code`, `version_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='电商提示词不可变版本快照表';

-- 14. 电商提示词缺陷归因反馈表
CREATE TABLE IF NOT EXISTS `ecom_prompt_feedback` (
  `id`            BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `prompt_code`   VARCHAR(64)   NOT NULL COMMENT '提示词编码',
  `version_no`    INT           DEFAULT NULL COMMENT '版本号',
  `feedback_type` VARCHAR(24)   NOT NULL COMMENT '反馈类型：adopted/rejected/refine_issue/manual_note',
  `issue_tag`     VARCHAR(64)   DEFAULT NULL COMMENT '电商缺陷标签：product_distortion/logo_garbled/color_shift/hand_clipping/face_consistency/safe_zone_overflow/compliance_violation/other',
  `feedback_text` VARCHAR(1000) DEFAULT NULL COMMENT '具体问题描述与有效修复写法',
  `project_id`    BIGINT        DEFAULT NULL COMMENT '关联项目ID',
  `user_id`       BIGINT        DEFAULT NULL COMMENT '反馈人ID',
  `create_time`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_ecom_prompt_fb_code_time` (`prompt_code`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='电商提示词采纳与缺陷归因反馈表';
