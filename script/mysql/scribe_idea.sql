-- ============================================================================
-- Nebula Scribe 增量表结构：灵感池（Ideas）
-- 承接从 0 到 1 的创作构思：支持独立脑洞（work_id 可为空）与作品内灵感，
-- 内置四级成熟度（seed/clue/scene/ready）、孵化追记（notes JSON）与转正记录（promotions JSON）。
-- 可重复执行（CREATE TABLE IF NOT EXISTS）。
-- ============================================================================

CREATE TABLE IF NOT EXISTS `scribe_idea` (
  `id`              bigint(20)   NOT NULL AUTO_INCREMENT COMMENT '灵感主键ID',
  `user_id`         bigint(20)   NOT NULL COMMENT '所属作者用户ID',
  `work_id`         bigint(20)   NULL DEFAULT NULL COMMENT '可选归属作品ID（为空表示独立脑洞/开书前想法）',
  `title`           varchar(160) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '可选简短标题',
  `content`         text         CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '核心灵感正文（支持多段纯文本/轻量Markdown）',
  `kind`            varchar(24)  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT 'plot' COMMENT '灵感类型：premise开书脑洞/plot情节/character人物/dialogue台词/world设定/memo随笔',
  `maturity`        varchar(16)  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT 'seed' COMMENT '四级成熟度：seed种子/clue线索/scene场景/ready可写',
  `status`          varchar(16)  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT 'active' COMMENT '生命周期状态：active养护中/used已采用/archived已归档',
  `tags`            text         CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '标签列表（JSON String数组）',
  `pinned`          tinyint(1)   NOT NULL DEFAULT 0 COMMENT '是否置顶：0否 1是',
  `notes`           text         CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '孵化追记与AI追问记录（JSON对象数组）',
  `promotions`      text         CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '转正沉淀记录（JSON对象数组）',
  `merged_from_ids` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '碰撞合并来源灵感ID列表（JSON Long数组）',
  `create_by`       bigint(20)   NULL DEFAULT NULL COMMENT '创建人ID',
  `create_time`     datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by`       bigint(20)   NULL DEFAULT NULL COMMENT '更新人ID',
  `update_time`     datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`         tinyint(4)   NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
  `delete_time`     datetime     NULL DEFAULT NULL COMMENT '删除时间',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_scribe_idea_user_status` (`user_id` ASC, `deleted` ASC, `status` ASC) USING BTREE,
  INDEX `idx_scribe_idea_work` (`work_id` ASC, `deleted` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '写作台灵感池表' ROW_FORMAT = DYNAMIC;
