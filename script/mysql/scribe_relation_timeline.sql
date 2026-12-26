-- ============================================================================
-- Nebula Scribe 第 1 批增量表结构：人物与设定关系边 + 故事时间线事件
-- 可重复执行（CREATE TABLE IF NOT EXISTS），字符集与既有 scribe_* 表保持一致
-- ============================================================================

CREATE TABLE IF NOT EXISTS `scribe_lore_relation` (
  `id`          bigint(20)   NOT NULL AUTO_INCREMENT COMMENT '关系边ID',
  `work_id`     bigint(20)   NOT NULL COMMENT '所属作品ID（归属校验走作品的 user_id）',
  `source_id`   bigint(20)   NOT NULL COMMENT '源设定条目ID（关联 scribe_lore_entry.id）',
  `target_id`   bigint(20)   NOT NULL COMMENT '目标设定条目ID（关联 scribe_lore_entry.id）',
  `label`       varchar(60)  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '关系标签，如：旧识 / 师徒 / 佩带',
  `category`    varchar(16)  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT 'other' COMMENT '关系类别：ally同盟/rival敌对/secret隐秘/belong归属/other关联',
  `note`        varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '关系补充说明与伏笔备注',
  `create_by`   bigint(20)   NULL DEFAULT NULL COMMENT '创建人ID',
  `create_time` datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by`   bigint(20)   NULL DEFAULT NULL COMMENT '更新人ID',
  `update_time` datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`     tinyint(4)   NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
  `delete_time` datetime     NULL DEFAULT NULL COMMENT '删除时间',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_scribe_rel_work` (`work_id` ASC, `deleted` ASC) USING BTREE,
  INDEX `idx_scribe_rel_endpoints` (`work_id` ASC, `source_id` ASC, `target_id` ASC, `deleted` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '写作台人物与设定关系边表' ROW_FORMAT = DYNAMIC;

CREATE TABLE IF NOT EXISTS `scribe_timeline_event` (
  `id`          bigint(20)    NOT NULL AUTO_INCREMENT COMMENT '时间线事件ID',
  `work_id`     bigint(20)    NOT NULL COMMENT '所属作品ID（归属校验走作品的 user_id）',
  `time_label`  varchar(80)   CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '故事内时间标签，如：三年前 · 霜降夜',
  `title`       varchar(120)  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '事件标题',
  `summary`     varchar(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '事件经过、因果与伏笔备忘',
  `track`       varchar(16)   CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT 'main' COMMENT '所属故事线：main主线/sub支线/hidden暗线/flashback回忆',
  `chapter_id`  bigint(20)    NULL DEFAULT NULL COMMENT '关联章节ID（可选，关联 scribe_chapter.id）',
  `lore_ids`    json          NULL COMMENT '涉及的设定条目ID数组，JSON 格式，如 [1,3,5]',
  `sort_order`  int(11)       NOT NULL DEFAULT 0 COMMENT '故事内排序值，按 1000 间隔稀疏分配',
  `create_by`   bigint(20)    NULL DEFAULT NULL COMMENT '创建人ID',
  `create_time` datetime      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by`   bigint(20)    NULL DEFAULT NULL COMMENT '更新人ID',
  `update_time` datetime      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`     tinyint(4)    NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
  `delete_time` datetime      NULL DEFAULT NULL COMMENT '删除时间',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_scribe_timeline_work_sort` (`work_id` ASC, `deleted` ASC, `sort_order` ASC) USING BTREE,
  INDEX `idx_scribe_timeline_chapter` (`work_id` ASC, `chapter_id` ASC, `deleted` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '写作台故事时间线事件表' ROW_FORMAT = DYNAMIC;
