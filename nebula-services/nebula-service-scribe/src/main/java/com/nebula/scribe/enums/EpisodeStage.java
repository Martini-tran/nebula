package com.nebula.scribe.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;

/**
 * 剧集制片生命周期阶段枚举
 * 1. 对应短剧生产看板的六大阶段：筹备大纲、分镜拆解、视频生成中、剪辑成片、待发布、已上线
 * 2. 提供接口入参合法性校验
 *
 * @date: 2026-12-26 17:32:00
 * @author xiangqian
 */
@Getter
@RequiredArgsConstructor
public enum EpisodeStage {

    /**
     * 筹备大纲
     */
    PLANNING("planning"),

    /**
     * 分镜拆解
     */
    STORYBOARDING("storyboarding"),

    /**
     * 视频生成中
     */
    PRODUCING("producing"),

    /**
     * 剪辑成片
     */
    EDITING("editing"),

    /**
     * 待发布
     */
    READY("ready"),

    /**
     * 已上线
     */
    PUBLISHED("published");

    /**
     * 持久化及接口传输编码
     */
    private final String code;

    /**
     * 校验编码是否为合法的剧集制片阶段
     *
     * @param code 待校验编码
     * @return 是否合法
     */
    public static boolean isValid(String code) {
        return code != null && Arrays.stream(values()).anyMatch(v -> v.code.equals(code));
    }
}
