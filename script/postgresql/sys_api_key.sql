-- Auto-converted from script/mysql/sys_api_key.sql for PostgreSQL 17

-- Note: TINYINT(1) columns are mapped to SMALLINT (0/1) for 100% MyBatis-Plus compatibility.



CREATE TABLE IF NOT EXISTS sys_api_key (
  id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  name varchar(100) NOT NULL,
  api_key varchar(512) NOT NULL,
  key_mask varchar(64) NOT NULL,
  scopes varchar(2048) NOT NULL,
  expire_time TIMESTAMP(0) NULL DEFAULT NULL,
  status SMALLINT NOT NULL DEFAULT 1,
  remark varchar(500) NULL DEFAULT NULL,
  create_by BIGINT NULL DEFAULT NULL,
  create_time TIMESTAMP(0) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_by BIGINT NULL DEFAULT NULL,
  update_time TIMESTAMP(0) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted SMALLINT NOT NULL DEFAULT 0,
  PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_sys_api_key_idx_user_id ON sys_api_key (user_id ASC);

DELETE FROM sys_role_menu WHERE menu_id IN (15, 1501, 1502, 1503, 2305, 2204);

DELETE FROM sys_menu WHERE id IN (15, 1501, 1502, 1503, 2305, 2204);

INSERT INTO sys_menu (id, parent_id, menu_type, menu_name, route_name, path, component, perms, icon, sort, visible, status) VALUES (15, 10, 2, 'API 密钥', 'SystemApiKey', '/system/api-key', 'system/api-key/index', 'system:api-key:list', 'lucide:key-round', 5, 1, 1);

INSERT INTO sys_menu (id, parent_id, menu_type, menu_name, perms, sort, visible, status) VALUES (1501, 15, 3, '新增密钥', 'system:api-key:add', 1, 1, 1);

INSERT INTO sys_menu (id, parent_id, menu_type, menu_name, perms, sort, visible, status) VALUES (1502, 15, 3, '修改密钥', 'system:api-key:edit', 2, 1, 1);

INSERT INTO sys_menu (id, parent_id, menu_type, menu_name, perms, sort, visible, status) VALUES (1503, 15, 3, '删除密钥', 'system:api-key:delete', 3, 1, 1);

INSERT INTO sys_menu (id, parent_id, menu_type, menu_name, perms, sort, visible, status) VALUES (2305, 23, 3, '接口发布文章', 'blog:article:publish', 5, 1, 1);

INSERT INTO sys_menu (id, parent_id, menu_type, menu_name, perms, sort, visible, status) VALUES (2204, 22, 3, '查询标签', 'blog:tag:query', 4, 1, 1);

INSERT INTO sys_role_menu (role_id, menu_id) SELECT role_id, 2204 FROM sys_role_menu WHERE menu_id = 22;

UPDATE blog_series_catalog c
   SET node_type = 1
  FROM blog_series s
 WHERE s.id = c.series_id
   AND s.chain_id IS NOT NULL
   AND c.node_type = 0
   AND c.title = '正文'
   AND c.children_count = 0;
