-- ============================================================================
-- Nebula Scribe 第 2 批增量表结构：视觉定妆（多图组、组内参考图、画风圣经、角色音色卡）
-- 可重复执行（CREATE TABLE IF NOT EXISTS），字符集与既有 scribe_* 表保持一致
-- ============================================================================

CREATE TABLE IF NOT EXISTS `scribe_casting_group` (
  `id`              bigint(20)    NOT NULL AUTO_INCREMENT COMMENT '定妆图集组ID',
  `work_id`         bigint(20)    NOT NULL COMMENT '所属作品ID（归属校验走作品的 user_id）',
  `character_id`    bigint(20)    NOT NULL COMMENT '关联设定条目ID（人物/场景/道具，关联 scribe_lore_entry.id）',
  `name`            varchar(80)   CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '图集组名称，如：常服定妆 · 城南捕快',
  `description`     varchar(500)  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '造型/服化道/空间光线说明',
  `episode_scope`   varchar(80)   CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '适用剧集或场次范围，如：第 1-12 集',
  `style`           varchar(32)   CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT 'cinematic_ancient' COMMENT '短剧视觉画风',
  `aspect_ratio`    varchar(16)   CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '9:16' COMMENT '目标画幅：9:16/16:9/3:4/1:1',
  `visual_prompt`   text          CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '一致性外貌与服化道/场景正向提示词',
  `negative_prompt` text          CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '负向排除提示词',
  `is_default`      tinyint(1)    NOT NULL DEFAULT 0 COMMENT '是否设为该资产默认出片组：0否 1是',
  `status`          varchar(16)   CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT 'draft' COMMENT '定妆状态：draft草稿/locked已定妆',
  `create_by`       bigint(20)    NULL DEFAULT NULL COMMENT '创建人ID',
  `create_time`     datetime      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by`       bigint(20)    NULL DEFAULT NULL COMMENT '更新人ID',
  `update_time`     datetime      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`         tinyint(4)    NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
  `delete_time`     datetime      NULL DEFAULT NULL COMMENT '删除时间',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_scribe_casting_grp_work` (`work_id` ASC, `deleted` ASC, `character_id` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '写作台视觉定妆图集组表' ROW_FORMAT = DYNAMIC;

CREATE TABLE IF NOT EXISTS `scribe_casting_image` (
  `id`          bigint(20)   NOT NULL AUTO_INCREMENT COMMENT '参考图ID',
  `work_id`     bigint(20)   NOT NULL COMMENT '所属作品ID',
  `group_id`    bigint(20)   NOT NULL COMMENT '所属定妆图集组ID（关联 scribe_casting_group.id）',
  `url`         mediumtext   CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '图片URL或DataURI（生产环境存对象存储URL）',
  `role`        varchar(32)  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT 'front' COMMENT '镜头/参考视角：front/turnaround/full_body/profile/expression/action/establishing/lighting/detail/other',
  `label`       varchar(80)  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '图片标题',
  `note`        varchar(400) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '生视频用途备注',
  `is_primary`  tinyint(1)   NOT NULL DEFAULT 0 COMMENT '是否为本组主参考图（Anchor）：0否 1是',
  `sort_order`  int(11)      NOT NULL DEFAULT 0 COMMENT '组内排序值，按 1000 间隔稀疏分配',
  `file_name`   varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '原始文件名',
  `width`       int(11)      NULL DEFAULT NULL COMMENT '图片宽度（像素）',
  `height`      int(11)      NULL DEFAULT NULL COMMENT '图片高度（像素）',
  `create_by`   bigint(20)   NULL DEFAULT NULL COMMENT '创建人ID',
  `create_time` datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by`   bigint(20)   NULL DEFAULT NULL COMMENT '更新人ID',
  `update_time` datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`     tinyint(4)   NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
  `delete_time` datetime     NULL DEFAULT NULL COMMENT '删除时间',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_scribe_casting_img_group` (`group_id` ASC, `deleted` ASC, `sort_order` ASC) USING BTREE,
  INDEX `idx_scribe_casting_img_work` (`work_id` ASC, `deleted` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '写作台定妆组内参考图表（一组多张）' ROW_FORMAT = DYNAMIC;

CREATE TABLE IF NOT EXISTS `scribe_style_bible` (
  `id`              bigint(20)   NOT NULL AUTO_INCREMENT COMMENT '画风圣经ID',
  `work_id`         bigint(20)   NOT NULL COMMENT '所属作品ID（一部作品一条有效记录）',
  `style`           varchar(32)  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT 'cinematic_ancient' COMMENT '全剧默认画风',
  `aspect_ratio`    varchar(16)  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '9:16' COMMENT '全剧默认画幅',
  `palette_note`    varchar(300) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '色彩与光影基调说明',
  `camera_language` varchar(300) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '统一镜头质感描述',
  `style_prompt`    text         CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '全局拼接至各镜头的生视频画风词缀',
  `negative_prompt` text         CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '全局负向排除词',
  `create_by`       bigint(20)   NULL DEFAULT NULL COMMENT '创建人ID',
  `create_time`     datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by`       bigint(20)   NULL DEFAULT NULL COMMENT '更新人ID',
  `update_time`     datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`         tinyint(4)   NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
  `delete_time`     datetime     NULL DEFAULT NULL COMMENT '删除时间',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_scribe_style_bible_work` (`work_id` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '写作台全剧画风圣经表' ROW_FORMAT = DYNAMIC;

CREATE TABLE IF NOT EXISTS `scribe_character_voice` (
  `id`            bigint(20)    NOT NULL AUTO_INCREMENT COMMENT '音色档案ID',
  `work_id`       bigint(20)    NOT NULL COMMENT '所属作品ID',
  `character_id`  bigint(20)    NOT NULL COMMENT '角色设定条目ID（关联 scribe_lore_entry.id）',
  `voice_tone`    varchar(200)  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '声线人设定位',
  `speaking_rate` decimal(4, 1) NOT NULL DEFAULT 4.5 COMMENT '基准语速（字/秒），用于分镜台测算台词耗时',
  `emotion_style` varchar(240)  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '情绪演艺基调',
  `tts_voice_id`  varchar(120)  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '外部 TTS / 克隆音色ID',
  `sample_note`   varchar(400)  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '配音与音效搭配备注',
  `create_by`     bigint(20)    NULL DEFAULT NULL COMMENT '创建人ID',
  `create_time`   datetime      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by`     bigint(20)    NULL DEFAULT NULL COMMENT '更新人ID',
  `update_time`   datetime      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`       tinyint(4)    NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
  `delete_time`   datetime      NULL DEFAULT NULL COMMENT '删除时间',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_scribe_voice_work_char` (`work_id` ASC, `character_id` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '写作台角色音色档案表' ROW_FORMAT = DYNAMIC;
