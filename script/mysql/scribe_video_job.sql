-- ============================================================================
-- Nebula Scribe 统一异步视频生成与 3D Depth AI 重绘任务表（MySQL 8.0+）
-- ============================================================================

CREATE TABLE IF NOT EXISTS `scribe_video_job` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '视频生成任务主键 ID',
  `user_id` BIGINT NOT NULL COMMENT '所属作者用户 ID',
  `work_id` BIGINT NOT NULL COMMENT '所属作品 ID',
  `episode_id` BIGINT NOT NULL COMMENT '所属分镜集 ID',
  `shot_id` BIGINT NOT NULL COMMENT '所属分镜镜头 ID',
  `studio3d_job_id` BIGINT NULL DEFAULT NULL COMMENT '可选关联 3D 渲染任务 ID',
  `provider_code` VARCHAR(48) NOT NULL DEFAULT 'comfyui' COMMENT '视频生成提供商编码：comfyui / workflow_export',
  `workflow_code` VARCHAR(64) NOT NULL DEFAULT 'wf_i2v_first_last' COMMENT '工作流模板编码：wf_depth_keyframe / wf_i2v_first_last / wf_v2v_depth_ref',
  `mode` VARCHAR(32) NOT NULL DEFAULT 'first_last_frame' COMMENT '生成模式：depth_keyframe / first_last_frame / v2v_depth_control / i2v',
  `request_snapshot_json` LONGTEXT NULL COMMENT '完整输入资产与控速参数快照 JSON',
  `compiled_workflow_json` LONGTEXT NULL COMMENT '参数注入后的可执行 ComfyUI Workflow JSON',
  `external_task_id` VARCHAR(160) NULL DEFAULT NULL COMMENT '上游服务商或 ComfyUI prompt_id',
  `status` VARCHAR(32) NOT NULL DEFAULT 'PENDING' COMMENT '任务状态：PENDING / SUBMITTED / RUNNING / UPLOADING / SUCCEEDED / FAILED',
  `progress` INT NOT NULL DEFAULT 0 COMMENT '执行进度 0~100',
  `result_url` TEXT NULL COMMENT '归档至 MinIO 后的永久访问直链',
  `result_take_id` VARCHAR(64) NULL DEFAULT NULL COMMENT '回写分镜抽卡池后生成的 Take ID',
  `error_message` TEXT NULL COMMENT '失败原因说明',
  `cost_ms` BIGINT NULL DEFAULT NULL COMMENT '总耗时（毫秒）',
  `create_by` BIGINT NULL DEFAULT NULL COMMENT '创建人',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` BIGINT NULL DEFAULT NULL COMMENT '更新人',
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除标记',
  PRIMARY KEY (`id`),
  KEY `idx_scribe_video_job_user_shot` (`user_id`, `work_id`, `shot_id`, `deleted`, `create_time`),
  KEY `idx_scribe_video_job_status` (`status`, `deleted`, `update_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Nebula Scribe 异步视频生成与 3D Depth AI 重绘任务表';
