package com.nebula.scribe.mcp.spi;

import lombok.Getter;
import org.springframework.util.StringUtils;

import java.util.Set;

/**
 * 写作台 MCP 场景工具集 Profile 枚举
 * 1. 支持客户端通过 {@code ?profile=writing|drama|full} 按创作场景裁剪下发给大模型的工具与全局说明
 * 2. 纯写小说场景使用 {@code writing} 可过滤全部短剧定妆/分镜/生图工具，显著降低每轮 Context Token 开销
 *
 * @date: 2026-12-31 17:32:00
 * @author xiangqian
 */
@Getter
public enum ScribeMcpProfile {

    /**
     * 全量模式（默认）：包含全部已注册的工具分组（含未来新扩展的分组）
     */
    FULL("full", "全量模式", Set.of()),

    /**
     * 小说写作与构思模式：仅挂载灵感池、作品章节、整包上传、四层记忆与设定关系时间线
     */
    WRITING("writing", "小说写作与构思", Set.of("ideas", "writing", "plot_upload", "memory", "world")),

    /**
     * 短剧制片与分镜模式：仅挂载作品章节、设定时间线、短剧定妆分镜发行、提示词生图与制片技能
     */
    DRAMA("drama", "短剧制片与分镜", Set.of("writing", "world", "drama", "image_prompt", "skills"));

    /**
     * URL 查询参数编码
     */
    private final String code;

    /**
     * 中文展示名称
     */
    private final String label;

    /**
     * 允许暴露的分组 ID 集合（空集合表示不限，暴露全部分组）
     */
    private final Set<String> allowedGroups;

    /**
     * 构造场景枚举
     *
     * @param code          编码
     * @param label         中文名称
     * @param allowedGroups 允许分组集合（空表示全量）
     */
    ScribeMcpProfile(String code, String label, Set<String> allowedGroups) {
        this.code = code;
        this.label = label;
        this.allowedGroups = allowedGroups;
    }

    /**
     * 解析请求中的 profile 参数，未知或空白值安全回退为 {@link #FULL}
     *
     * @param raw 原始参数字符串
     * @return 解析后的场景枚举
     */
    public static ScribeMcpProfile resolve(String raw) {
        if (!StringUtils.hasText(raw)) {
            return FULL;
        }
        String normalized = raw.trim().toLowerCase();
        for (ScribeMcpProfile item : values()) {
            if (item.code.equals(normalized)) {
                return item;
            }
        }
        return FULL;
    }

    /**
     * 判断指定分组是否在当前 Profile 允许暴露范围内
     *
     * @param groupId 工具分组 ID
     * @return true 表示包含该分组
     */
    public boolean includesGroup(String groupId) {
        return allowedGroups.isEmpty() || allowedGroups.contains(groupId);
    }
}
