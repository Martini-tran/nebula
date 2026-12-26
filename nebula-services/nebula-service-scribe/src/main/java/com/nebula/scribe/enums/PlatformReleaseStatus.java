package com.nebula.scribe.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;

/**
 * 单集在单平台的发布状态枚举
 * 1. 描述单集在各渠道的排期与审核进度：未排期、审核中、已定时、已发布、驳回需改
 * 2. 提供平台发布状态合法性校验
 *
 * @date: 2026-12-26 17:32:00
 * @author xiangqian
 */
@Getter
@RequiredArgsConstructor
public enum PlatformReleaseStatus {

    /**
     * 未排期
     */
    UNSCHEDULED("unscheduled"),

    /**
     * 平台审核中
     */
    REVIEWING("reviewing"),

    /**
     * 已定时待发
     */
    SCHEDULED("scheduled"),

    /**
     * 已发布上线
     */
    PUBLISHED("published"),

    /**
     * 审核驳回需修改
     */
    REJECTED("rejected");

    /**
     * 持久化及接口传输编码
     */
    private final String code;

    /**
     * 校验编码是否为合法的平台发布状态
     *
     * @param code 待校验状态编码
     * @return 是否合法
     */
    public static boolean isValid(String code) {
        return code != null && Arrays.stream(values()).anyMatch(v -> v.code.equals(code));
    }
}
