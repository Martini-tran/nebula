-- Auto-converted from script/mysql/scribe_mcp.sql for PostgreSQL 17

-- Note: TINYINT(1) columns are mapped to SMALLINT (0/1) for 100% MyBatis-Plus compatibility.



DELETE FROM sys_role_menu WHERE menu_id IN (60, 6001, 6002, 6003, 6004);

DELETE FROM sys_menu WHERE id IN (6001, 6002, 6003, 6004, 60);

INSERT INTO sys_menu (id, parent_id, menu_type, menu_name, perms, sort, visible, status) VALUES (60, 0, 1, '写作台', NULL, 260, 1, 1);

INSERT INTO sys_menu (id, parent_id, menu_type, menu_name, perms, sort, visible, status) VALUES (6001, 60, 3, 'MCP 读取写作台', 'scribe:read', 101, 1, 1);

INSERT INTO sys_menu (id, parent_id, menu_type, menu_name, perms, sort, visible, status) VALUES (6002, 60, 3, 'MCP 写作与剧情上传', 'scribe:chapter:write', 102, 1, 1);

INSERT INTO sys_menu (id, parent_id, menu_type, menu_name, perms, sort, visible, status) VALUES (6003, 60, 3, 'MCP 维护设定与时间线', 'scribe:lore:write', 103, 1, 1);

INSERT INTO sys_menu (id, parent_id, menu_type, menu_name, perms, sort, visible, status) VALUES (6004, 60, 3, 'MCP 短剧定妆分镜发行', 'scribe:drama:write', 104, 1, 1);
