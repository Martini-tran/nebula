-- ============================================================================
-- Nebula Scribe 3D 制片工坊持久化建表脚本（MySQL 8.0+）
-- 包含：
--   1. scribe_studio3d_project    : 3D 场景工程主表（支持 .blend 归档与模型库资产绑定）
--   2. scribe_studio3d_shot       : 3D 工程镜头与帧区间编排表（支持关联作品分镜）
--   3. scribe_studio3d_render_job : 3D 渲染与出片任务队列（支持双路线产物归档与一键回写分镜）
-- ============================================================================

-- 1. 3D 场景工程主表
CREATE TABLE IF NOT EXISTS `scribe_studio3d_project` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '3D 场景工程主键 ID',
  `user_id` BIGINT NOT NULL COMMENT '所属作者用户 ID',
  `work_id` BIGINT NULL DEFAULT NULL COMMENT '可选关联作品 ID',
  `work_title` VARCHAR(160) NULL DEFAULT NULL COMMENT '关联作品标题快照',
  `episode_label` VARCHAR(160) NULL DEFAULT NULL COMMENT '集数或场次备注',
  `name` VARCHAR(160) NOT NULL COMMENT '3D 场景工程名称',
  `pipeline_mode` VARCHAR(32) NOT NULL DEFAULT 'depth_ai_restyle' COMMENT '出片路线：blender_direct / depth_ai_restyle',
  `render_engine` VARCHAR(32) NOT NULL DEFAULT 'workbench_depth' COMMENT '渲染引擎：eevee_next / cycles / workbench_depth',
  `aspect_ratio` VARCHAR(16) NOT NULL DEFAULT '9:16' COMMENT '画幅比例：9:16 / 16:9 / 1:1',
  `fps` INT NOT NULL DEFAULT 16 COMMENT '目标帧率',
  `blender_version` VARCHAR(64) NOT NULL DEFAULT 'Blender 4.2 LTS' COMMENT 'Blender 版本说明',
  `blend_file_name` VARCHAR(260) NULL DEFAULT NULL COMMENT '工程文件名',
  `blend_file_url` TEXT NULL COMMENT 'MinIO 工程文件直链（.blend/.zip）',
  `blend_file_size` BIGINT NOT NULL DEFAULT 0 COMMENT '工程文件大小（字节）',
  `status` VARCHAR(32) NOT NULL DEFAULT 'blocking' COMMENT '工程状态：blocking / ready / rendering / done',
  `description` TEXT NULL COMMENT '工程说明与布景备注',
  `bound_assets` TEXT NULL COMMENT '绑定 3D 模型库资产 JSON 数组',
  `create_by` BIGINT NULL DEFAULT NULL COMMENT '创建人',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` BIGINT NULL DEFAULT NULL COMMENT '更新人',
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除标记（0正常 1删除）',
  `delete_time` DATETIME NULL DEFAULT NULL COMMENT '删除时间',
  PRIMARY KEY (`id`),
  KEY `idx_studio3d_project_user_update` (`user_id`, `deleted`, `update_time`),
  KEY `idx_studio3d_project_work` (`user_id`, `work_id`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Nebula Scribe 3D 场景工程主表';

-- 2. 3D 场景镜头编排表
CREATE TABLE IF NOT EXISTS `scribe_studio3d_shot` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '3D 镜头主键 ID',
  `project_id` BIGINT NOT NULL COMMENT '所属 3D 场景工程 ID',
  `user_id` BIGINT NOT NULL COMMENT '所属作者用户 ID',
  `sort_order` INT NOT NULL DEFAULT 0 COMMENT '镜头排序序号',
  `shot_no` VARCHAR(32) NOT NULL COMMENT '镜号（如 S01）',
  `title` VARCHAR(160) NOT NULL COMMENT '镜头名称',
  `start_frame` INT NOT NULL DEFAULT 1 COMMENT '起始帧',
  `end_frame` INT NOT NULL DEFAULT 80 COMMENT '结束帧',
  `camera_move` VARCHAR(200) NULL DEFAULT NULL COMMENT '机位与运镜说明',
  `motion_note` VARCHAR(500) NULL DEFAULT NULL COMMENT '动作或路径约束备注',
  `linked_episode_id` BIGINT NULL DEFAULT NULL COMMENT '可选直连作品分镜集 ID',
  `linked_shot_id` BIGINT NULL DEFAULT NULL COMMENT '可选直连作品分镜镜头 ID',
  `status` VARCHAR(32) NOT NULL DEFAULT 'draft' COMMENT '镜头状态：draft / exported / rendered',
  `create_by` BIGINT NULL DEFAULT NULL COMMENT '创建人',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` BIGINT NULL DEFAULT NULL COMMENT '更新人',
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除标记',
  PRIMARY KEY (`id`),
  KEY `idx_studio3d_shot_project` (`project_id`, `deleted`, `sort_order`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Nebula Scribe 3D 场景镜头编排表';

-- 3. 3D 渲染与出片任务表
CREATE TABLE IF NOT EXISTS `scribe_studio3d_render_job` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '3D 渲染任务主键 ID',
  `user_id` BIGINT NOT NULL COMMENT '所属作者用户 ID',
  `project_id` BIGINT NOT NULL COMMENT '所属 3D 场景工程 ID',
  `project_name` VARCHAR(160) NOT NULL COMMENT '工程名称快照',
  `shot_id` BIGINT NULL DEFAULT NULL COMMENT '目标 3D 镜头 ID（空表示整工程序列）',
  `shot_label` VARCHAR(200) NOT NULL COMMENT '镜头标签快照',
  `work_id` BIGINT NULL DEFAULT NULL COMMENT '关联作品 ID',
  `work_title` VARCHAR(160) NULL DEFAULT NULL COMMENT '关联作品标题快照',
  `pipeline_mode` VARCHAR(32) NOT NULL DEFAULT 'depth_ai_restyle' COMMENT '出片路线',
  `render_engine` VARCHAR(32) NOT NULL DEFAULT 'workbench_depth' COMMENT '渲染引擎',
  `resolution` VARCHAR(32) NOT NULL DEFAULT '720x1280' COMMENT '输出分辨率',
  `fps` INT NOT NULL DEFAULT 16 COMMENT '输出帧率',
  `samples` INT NOT NULL DEFAULT 32 COMMENT '渲染采样数',
  `status` VARCHAR(32) NOT NULL DEFAULT 'queued' COMMENT '任务状态：queued / running / succeeded / failed',
  `progress` INT NOT NULL DEFAULT 0 COMMENT '渲染进度 0~100',
  `outputs` TEXT NULL COMMENT '渲染产物清单 JSON 数组（含 MinIO URL）',
  `error_message` TEXT NULL COMMENT '失败错误详情',
  `pushed_episode_id` BIGINT NULL DEFAULT NULL COMMENT '最近一次回写到的分镜集 ID',
  `pushed_shot_id` BIGINT NULL DEFAULT NULL COMMENT '最近一次回写到的分镜镜头 ID',
  `pushed_at` DATETIME NULL DEFAULT NULL COMMENT '最近一次回写分镜时间',
  `create_by` BIGINT NULL DEFAULT NULL COMMENT '创建人',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` BIGINT NULL DEFAULT NULL COMMENT '更新人',
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除标记',
  PRIMARY KEY (`id`),
  KEY `idx_studio3d_render_user_create` (`user_id`, `deleted`, `create_time`),
  KEY `idx_studio3d_render_project` (`project_id`, `deleted`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Nebula Scribe 3D 渲染与出片任务表';
