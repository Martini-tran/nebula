package com.nebula.scribe.mcp.spi;

/**
 * 写作台 MCP 授权范围常量定义
 * 1. 为后续演进细粒度权限预留统一 Scope 标识，便于工具注册与前端文档页展示
 * 2. 当前阶段默认不启用细粒度 Scope 拦截，开启配置项后自动按此常量生效
 *
 * @date: 2026-12-26 17:45:00
 * @author xiangqian
 */
public final class ScribeMcpScopes {

    /**
     * 只读范围：读取作品、目录、章节正文、设定、关系、时间线、定妆、分镜与发行状态
     */
    public static final String READ = "scribe:read";

    /**
     * 写作与剧情上传范围：新建/更新作品、分卷、章节及批量上传正文
     */
    public static final String CHAPTER_WRITE = "scribe:chapter:write";

    /**
     * 世界观范围：新建/更新设定条目、设定关系网与剧情时间线事件
     */
    public static final String LORE_WRITE = "scribe:lore:write";

    /**
     * 短剧制片范围：视觉定妆、画风圣经、角色音色、分镜台、抽卡回写与多平台发行配置
     */
    public static final String DRAMA_WRITE = "scribe:drama:write";

    /**
     * 禁止实例化工具常量类
     */
    private ScribeMcpScopes() {
    }
}
