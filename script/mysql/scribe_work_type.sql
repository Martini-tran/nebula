-- 为写作台作品表补充「作品形态（work_type）」与「能力模块开关（enabled_modules）」
-- 1. work_type: novel（小说，默认）/ script（标准剧本与视频脚本）/ short_drama（短剧与漫剧）/ world_ip（IP 世界观圣经）
-- 2. enabled_modules: JSON 字符串数组，为空时按 work_type 自动回退到默认能力组合

ALTER TABLE scribe_work
    ADD COLUMN work_type VARCHAR(32) NOT NULL DEFAULT 'novel' COMMENT '作品形态：novel/script/short_drama/world_ip' AFTER title,
    ADD COLUMN enabled_modules VARCHAR(512) NULL COMMENT '启用的能力模块JSON数组（为空时按work_type取默认组合）' AFTER work_type;

CREATE INDEX idx_scribe_work_user_type ON scribe_work (user_id, work_type, deleted);
