-- Auto-converted from script/mysql/scribe_work_type.sql for PostgreSQL 17

-- Note: TINYINT(1) columns are mapped to SMALLINT (0/1) for 100% MyBatis-Plus compatibility.



ALTER TABLE scribe_work
    ADD COLUMN work_type VARCHAR(32) NOT NULL DEFAULT 'novel' ,
    ADD COLUMN enabled_modules VARCHAR(512) NULL;

CREATE INDEX idx_scribe_work_user_type ON scribe_work (user_id, work_type, deleted);
