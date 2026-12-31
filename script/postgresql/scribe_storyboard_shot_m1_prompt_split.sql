-- ============================================================================
-- Nebula Scribe M1 增量脚本（PostgreSQL 17 幂等版）：
-- 分镜镜头区分「首帧生图提示词」与「图生视频提示词」并增加控速防漂移配置
-- ============================================================================

ALTER TABLE scribe_storyboard_shot
  ADD COLUMN IF NOT EXISTS image_prompt TEXT NULL;

ALTER TABLE scribe_storyboard_shot
  ADD COLUMN IF NOT EXISTS video_config VARCHAR(1000) NULL DEFAULT NULL;
