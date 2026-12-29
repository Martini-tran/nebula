package com.nebula.scribe.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 作品可选能力模块枚举（Capabilities）
 * 1. 通过能力组合代替无限细分作品类型，支持作者按需开启或隐藏工作台模块
 * 2. 同时供 MCP 开场圣经与前端工作台按需裁剪工具与菜单
 *
 * @author nebula
 */
@Getter
@RequiredArgsConstructor
public enum WorkModule {

    EDITOR("editor", "正文 / 剧本编辑器"),
    MEMORY("memory", "4 层记忆与 RAG"),
    LORE("lore", "设定库"),
    TIMELINE("timeline", "故事时间线"),
    RELATIONS("relations", "人物关系图"),
    CASTING("casting", "视觉定妆与画风圣经"),
    VOICE("voice", "角色音色卡"),
    STORYBOARD("storyboard", "短剧分镜台"),
    CANVAS("canvas", "视频无限画布"),
    EPISODES("episodes", "剧集与多平台发行");

    private final String code;
    private final String label;

    public static boolean isValid(String code) {
        if (code == null || code.isBlank()) {
            return false;
        }
        for (WorkModule value : values()) {
            if (value.code.equals(code)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 规范化模块列表：去重保序；为空时回退到作品形态的默认能力组合
     */
    public static List<String> resolveOrDefault(List<String> requested, WorkType workType) {
        WorkType safeType = workType != null ? workType : WorkType.NOVEL;
        if (requested == null || requested.isEmpty()) {
            return safeType.getDefaultModules();
        }
        Set<String> clean = new LinkedHashSet<>();
        for (String item : requested) {
            if (item != null && isValid(item.trim())) {
                clean.add(item.trim());
            }
        }
        return clean.isEmpty() ? safeType.getDefaultModules() : List.copyOf(clean);
    }
}
