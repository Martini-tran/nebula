-- Auto-converted from script/mysql/space_mcp.sql for PostgreSQL 17

-- Note: TINYINT(1) columns are mapped to SMALLINT (0/1) for 100% MyBatis-Plus compatibility.



DELETE FROM sys_role_menu WHERE menu_id IN (4001, 4002, 4003);

DELETE FROM sys_menu WHERE id IN (4001, 4002, 4003);

INSERT INTO sys_menu (id, parent_id, menu_type, menu_name, perms, sort, visible, status) VALUES (4001, 40, 3, 'MCP 读取个人空间', 'space:me:read', 101, 1, 1);

INSERT INTO sys_menu (id, parent_id, menu_type, menu_name, perms, sort, visible, status) VALUES (4002, 40, 3, 'MCP 写日报周报', 'space:report:write', 102, 1, 1);

INSERT INTO sys_menu (id, parent_id, menu_type, menu_name, perms, sort, visible, status) VALUES (4003, 40, 3, 'MCP 写任务与笔记', 'space:me:write', 103, 1, 1);
