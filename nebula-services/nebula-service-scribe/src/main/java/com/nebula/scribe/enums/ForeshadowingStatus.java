package com.nebula.scribe.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;

/**
 * 伏笔回收状态枚举
 * 1. 描述伏笔从埋设（open）到回收（paid_off）或废弃（abandoned）的生命周期状态
 * 2. 提供接口入参合法性校验
 *
 * @date: 2026-12-26 18:05:00
 * @author xiangqian
 */
@Getter
@RequiredArgsConstructor
public enum ForeshadowingStatus {

    /**
     * 未回收（仍在生效，AI 写作上下文默认主动注入）
     */
    OPEN("open"),

    /**
     * 已回收
     */
    PAID_OFF("paid_off"),

    /**
     * 已废弃（改纲放弃，不再提醒 AI 填坑）
     */
    ABANDONED("abandoned");

    /**
     * 持久化及接口传输编码
     */
    private final String code;

    /**
     * 校验状态编码是否合法
     *
     * @param code 待校验编码
     * @return 是否合法
     */
    public static boolean isValid(String code) {
        return code != null && Arrays.stream(values()).anyMatch(v -> v.code.equals(code));
    }
}
