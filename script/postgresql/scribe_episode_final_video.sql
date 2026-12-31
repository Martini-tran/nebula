-- Auto-converted from script/mysql/scribe_episode_final_video.sql for PostgreSQL 17

-- Note: TINYINT(1) columns are mapped to SMALLINT (0/1) for 100% MyBatis-Plus compatibility.



ALTER TABLE scribe_storyboard_episode
    ADD COLUMN final_video_url VARCHAR(1024) NULL ,
    ADD COLUMN final_video_duration_sec INTEGER NULL ,
    ADD COLUMN final_video_updated_at TIMESTAMP(0) NULL;
