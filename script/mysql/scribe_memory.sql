-- ============================================================================
-- Nebula Scribe 第 5 批增量表结构：长篇小说 4 层记忆系统（V1：L0 文风规则、L1 单章记忆卡、L2 伏笔账本与实体状态快照）
-- 可重复执行（CREATE TABLE IF NOT EXISTS），字符集与既有 scribe_* 表保持一致
-- ============================================================================

CREATE TABLE IF NOT EXISTS `scribe_writing_style` (
  `id`             bigint(20)   NOT NULL AUTO_INCREMENT COMMENT '文风规则ID',
  `work_id`        bigint(20)   NOT NULL COMMENT '所属作品ID（一部作品一条有效配置）',
  `pov`            varchar(80)  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '叙事视角与人称规范（如：第三人称有限视角·紧跟主角）',
  `tense_and_tone` varchar(300) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '语言基调与文风要求（如：冷峻克制、古风白描、少用现代网文套话）',
  `pacing_rule`    varchar(300) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '节奏与章末断章规范（如：每 500 字一个小冲突，章尾留钩子）',
  `taboo_rules`    text         CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '忌讳词与世界观红线列表（JSON String数组）',
  `prompt_rules`   text         CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '补充常驻写作约束（注入每次 AI 生成与 MCP 上下文）',
  `create_by`      bigint(20)   NULL DEFAULT NULL COMMENT '创建人ID',
  `create_time`    datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by`      bigint(20)   NULL DEFAULT NULL COMMENT '更新人ID',
  `update_time`    datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`        tinyint(4)   NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
  `delete_time`    datetime     NULL DEFAULT NULL COMMENT '删除时间',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_scribe_writing_style_work` (`work_id` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '写作台作品文风与硬规则记忆表（L0）' ROW_FORMAT = DYNAMIC;

CREATE TABLE IF NOT EXISTS `scribe_chapter_memory` (
  `id`                bigint(20)   NOT NULL AUTO_INCREMENT COMMENT '单章记忆卡ID',
  `work_id`           bigint(20)   NOT NULL COMMENT '所属作品ID',
  `chapter_id`        bigint(20)   NOT NULL COMMENT '关联章节ID（唯一，关联 scribe_chapter.id）',
  `summary`           text         CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '本章核心剧情摘要（建议 150~400 字）',
  `key_events`        text         CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '本章关键事实与转折列表（JSON String数组）',
  `featured_lore_ids` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '本章出场人物/场景/道具设定ID列表（JSON Long数组）',
  `ending_hook`       varchar(400) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '章尾状态与悬念钩子（用于下一章无缝衔接）',
  `source_revision`   bigint(20)   NULL DEFAULT NULL COMMENT '提炼该记忆卡时的章节修订号（用于检测正文是否已变更）',
  `create_by`         bigint(20)   NULL DEFAULT NULL COMMENT '创建人ID',
  `create_time`       datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by`         bigint(20)   NULL DEFAULT NULL COMMENT '更新人ID',
  `update_time`       datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`           tinyint(4)   NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
  `delete_time`       datetime     NULL DEFAULT NULL COMMENT '删除时间',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_scribe_ch_mem_chapter` (`chapter_id` ASC) USING BTREE,
  INDEX `idx_scribe_ch_mem_work` (`work_id` ASC, `deleted` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '写作台单章记忆卡表（L1）' ROW_FORMAT = DYNAMIC;

CREATE TABLE IF NOT EXISTS `scribe_foreshadowing` (
  `id`                 bigint(20)   NOT NULL AUTO_INCREMENT COMMENT '伏笔主键ID',
  `work_id`            bigint(20)   NOT NULL COMMENT '所属作品ID',
  `title`              varchar(120) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '伏笔简短标题',
  `detail`             text         CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '伏笔具体内容与埋设细节',
  `status`             varchar(16)  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT 'open' COMMENT '回收状态：open未回收/paid_off已回收/abandoned已废弃',
  `priority`           varchar(16)  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT 'medium' COMMENT '重要度：high高/medium中/low低',
  `planted_chapter_id` bigint(20)   NULL DEFAULT NULL COMMENT '首次埋设章节ID',
  `payoff_chapter_id`  bigint(20)   NULL DEFAULT NULL COMMENT '实际回收章节ID（status=paid_off 时填写）',
  `payoff_hint`        varchar(400) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '计划回收时机或方向提示',
  `related_lore_ids`   varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '关联人物/道具/地点设定ID列表（JSON Long数组）',
  `create_by`          bigint(20)   NULL DEFAULT NULL COMMENT '创建人ID',
  `create_time`        datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by`          bigint(20)   NULL DEFAULT NULL COMMENT '更新人ID',
  `update_time`        datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`            tinyint(4)   NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
  `delete_time`        datetime     NULL DEFAULT NULL COMMENT '删除时间',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_scribe_foreshadow_work` (`work_id` ASC, `deleted` ASC, `status` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '写作台伏笔追踪账本表（L2）' ROW_FORMAT = DYNAMIC;

CREATE TABLE IF NOT EXISTS `scribe_entity_state` (
  `id`               bigint(20)   NOT NULL AUTO_INCREMENT COMMENT '实体状态快照ID',
  `work_id`          bigint(20)   NOT NULL COMMENT '所属作品ID',
  `lore_entry_id`    bigint(20)   NOT NULL COMMENT '关联设定条目ID（人物/物品/势力，关联 scribe_lore_entry.id）',
  `as_of_chapter_id` bigint(20)   NULL DEFAULT NULL COMMENT '截至哪一章的状态快照',
  `current_location` varchar(120) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '当前所处位置或归属地',
  `status_summary`   varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '当前最新核心状态（伤势/修为/身份暴露度/损坏情况等）',
  `possessions`      text         CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '当前持有关键物品或线索列表（JSON String数组）',
  `active_goals`     varchar(400) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '当前阶段核心目标或动机',
  `secret_knowledge` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '已知或未知的关键秘密边界（防信息越权吃书）',
  `create_by`        bigint(20)   NULL DEFAULT NULL COMMENT '创建人ID',
  `create_time`      datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by`        bigint(20)   NULL DEFAULT NULL COMMENT '更新人ID',
  `update_time`      datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`          tinyint(4)   NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
  `delete_time`      datetime     NULL DEFAULT NULL COMMENT '删除时间',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_scribe_entity_state_lore` (`work_id` ASC, `lore_entry_id` ASC) USING BTREE,
  INDEX `idx_scribe_entity_state_work` (`work_id` ASC, `deleted` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '写作台人物与关键实体最新状态快照表（L2）' ROW_FORMAT = DYNAMIC;
