-- ============================================================================
-- Nebula Scribe M1 增量脚本：分镜镜头区分「首帧生图提示词」与「图生视频提示词」并增加控速防漂移配置
-- 可重复执行（通过 information_schema 判断列是否存在）
-- ============================================================================

SET @col_image_prompt := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'scribe_storyboard_shot'
    AND COLUMN_NAME = 'image_prompt'
);
SET @sql_add_image_prompt := IF(
  @col_image_prompt = 0,
  'ALTER TABLE `scribe_storyboard_shot` ADD COLUMN `image_prompt` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT ''单镜首帧生图提示词（融合定妆外貌/场景/画风圣经）'' AFTER `sfx`',
  'SELECT 1'
);
PREPARE stmt1 FROM @sql_add_image_prompt;
EXECUTE stmt1;
DEALLOCATE PREPARE stmt1;

SET @col_video_config := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'scribe_storyboard_shot'
    AND COLUMN_NAME = 'video_config'
);
SET @sql_add_video_config := IF(
  @col_video_config = 0,
  'ALTER TABLE `scribe_storyboard_shot` ADD COLUMN `video_config` varchar(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT ''单镜生视频结构化控速与防漂移配置（JSON）'' AFTER `video_prompt`',
  'SELECT 1'
);
PREPARE stmt2 FROM @sql_add_video_config;
EXECUTE stmt2;
DEALLOCATE PREPARE stmt2;
