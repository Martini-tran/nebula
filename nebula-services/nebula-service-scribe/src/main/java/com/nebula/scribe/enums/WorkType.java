package com.nebula.scribe.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.List;

/**
 * 作品创作形态枚举
 * 1. 收敛为 4 个核心主形态：小说（novel）、标准剧本/视频脚本（script）、短剧/漫剧（short_drama）、IP 世界观圣经（world_ip）
 * 2. 决定默认启用的能力模块组合、RAG 切片策略（散文窗口 vs 场次原子切块）及写作上下文渲染模板
 *
 * @author nebula
 */
@Getter
@RequiredArgsConstructor
public enum WorkType {

    NOVEL("novel", "小说", List.of("editor", "memory", "lore", "timeline", "relations")),
    SCRIPT("script", "剧本 / 视频脚本", List.of("editor", "memory", "lore", "timeline", "voice")),
    SHORT_DRAMA("short_drama", "短剧 / 漫剧", List.of(
            "editor", "memory", "lore", "timeline", "relations",
            "casting", "voice", "storyboard", "canvas", "episodes")),
    WORLD_IP("world_ip", "IP 世界观圣经", List.of("lore", "timeline", "relations", "casting", "voice", "memory"));

    private final String code;
    private final String label;
    private final List<String> defaultModules;

    /**
     * 是否属于场次/分镜结构化脚本形态（驱动场次级 RAG 切块与剧本上下文模板）
     */
    public boolean isStructuredScript() {
        return this == SCRIPT || this == SHORT_DRAMA;
    }

    /**
     * 校验编码是否合法
     */
    public static boolean isValid(String code) {
        if (code == null || code.isBlank()) {
            return false;
        }
        for (WorkType value : values()) {
            if (value.code.equals(code)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 解析作品形态，空值或未知值默认回退为 {@link #NOVEL}（向后兼容存量作品）
     */
    public static WorkType ofOrDefault(String code) {
        if (code == null || code.isBlank()) {
            return NOVEL;
        }
        for (WorkType value : values()) {
            if (value.code.equals(code)) {
                return value;
            }
        }
        return NOVEL;
    }
}
