package com.nebula.scribe.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;

/**
 * 分镜单镜出片状态枚举
 * 1. 描述单镜从脚本草稿到首帧就绪、视频已出直至定稿的生产流转状态
 * 2. 提供接口入参的合法性校验方法
 *
 * @date: 2026-12-26 17:32:00
 * @author xiangqian
 */
@Getter
@RequiredArgsConstructor
public enum ShotStatus {

    /**
     * 脚本草稿
     */
    DRAFT("draft"),

    /**
     * 首帧参考图已就绪
     */
    KEYFRAME_READY("keyframe_ready"),

    /**
     * 视频片段已生成
     */
    VIDEO_READY("video_ready"),

    /**
     * 已定稿入片
     */
    APPROVED("approved");

    /**
     * 持久化及接口传输编码
     */
    private final String code;

    /**
     * 校验编码是否为合法的镜头出片状态
     *
     * @param code 待校验编码
     * @return 是否合法
     */
    public static boolean isValid(String code) {
        return code != null && Arrays.stream(values()).anyMatch(v -> v.code.equals(code));
    }
}
