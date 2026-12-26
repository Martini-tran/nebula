/*
 写作台 MCP 预留授权范围（权限码），增量脚本，可重复执行。

 说明：
 - 当前写作台 MCP 默认不启用细粒度 Scope 校验（nebula.scribe.mcp.enforce-scope=false），
   凭有效 API Key 或登录态即可使用全部工具。
 - 后续开启细粒度权限区分后，执行本脚本并在后台签发 API Key 时勾选以下范围即可：
   scribe:read           读取作品、目录、章节、设定、关系、时间线、定妆、分镜与发行状态
   scribe:chapter:write  新建/更新作品、分卷、章节及批量上传剧情正文
   scribe:lore:write     新建/更新设定条目、设定关系网与剧情时间线
   scribe:drama:write    视觉定妆、画风圣经、音色、分镜台、抽卡回写与多平台发行配置
*/

SET NAMES utf8mb4;

DELETE FROM `sys_role_menu` WHERE `menu_id` IN (60, 6001, 6002, 6003, 6004);
DELETE FROM `sys_menu` WHERE `id` IN (6001, 6002, 6003, 6004, 60);

INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_type`, `menu_name`, `perms`, `sort`, `visible`, `status`) VALUES (60, 0, 1, '写作台', NULL, 260, 1, 1);
INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_type`, `menu_name`, `perms`, `sort`, `visible`, `status`) VALUES (6001, 60, 3, 'MCP 读取写作台', 'scribe:read', 101, 1, 1);
INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_type`, `menu_name`, `perms`, `sort`, `visible`, `status`) VALUES (6002, 60, 3, 'MCP 写作与剧情上传', 'scribe:chapter:write', 102, 1, 1);
INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_type`, `menu_name`, `perms`, `sort`, `visible`, `status`) VALUES (6003, 60, 3, 'MCP 维护设定与时间线', 'scribe:lore:write', 103, 1, 1);
INSERT INTO `sys_menu` (`id`, `parent_id`, `menu_type`, `menu_name`, `perms`, `sort`, `visible`, `status`) VALUES (6004, 60, 3, 'MCP 短剧定妆分镜发行', 'scribe:drama:write', 104, 1, 1);
