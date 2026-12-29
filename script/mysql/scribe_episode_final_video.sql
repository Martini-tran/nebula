-- 为短剧分镜集表补充「整集成片 MP4」字段（FFmpeg 一键拼接合成产物）
ALTER TABLE scribe_storyboard_episode
    ADD COLUMN final_video_url VARCHAR(1024) NULL COMMENT 'FFmpeg 合成的整集成片 MP4 直链' AFTER cliffhanger,
    ADD COLUMN final_video_duration_sec INT NULL COMMENT '整集成片总时长（秒）' AFTER final_video_url,
    ADD COLUMN final_video_updated_at DATETIME NULL COMMENT '整集成片最近合成时间' AFTER final_video_duration_sec;
