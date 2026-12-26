package com.nebula.scribe.enums;

import java.util.Arrays;

/**
 * 视觉定妆图集组状态枚举
 * 1. 标识图集组处于草稿补图阶段还是已定妆锁定状态
 *
 * @date: 2026-12-26 17:23:00
 * @author xiangqian
 */
public enum CastingGroupStatus {

    /**
     * 草稿待补图
     */
    DRAFT("draft"),

    /**
     * 已定妆可出片
     */
    LOCKED("locked");

    /**
     * 状态编码
     */
    private final String code;

    /**
     * 构造定妆组状态枚举项
     *
     * @param code 状态小写编码
     */
    CastingGroupStatus(String code) {
        this.code = code;
    }

    /**
     * 获取状态编码
     *
     * @return 状态小写编码
     */
    public String getCode() {
        return code;
    }

    /**
     * 校验定妆组状态是否合法
     *
     * @param code 待校验状态编码
     * @return 合法返回 true，否则返回 false
     */
    public static boolean isValid(String code) {
        return Arrays.stream(values()).anyMatch(s -> s.code.equals(code));
    }
}
