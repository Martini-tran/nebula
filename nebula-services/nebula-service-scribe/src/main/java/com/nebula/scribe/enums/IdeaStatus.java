package com.nebula.scribe.enums;

import java.util.Arrays;

/**
 * 灵感生命周期状态枚举
 * 1. 区分活跃养护、已转正采用及已归档三种状态
 * 2. 提供状态编码合法性校验
 *
 * @date: 2026-12-31 15:38:00
 * @author xiangqian
 */
public enum IdeaStatus {

    /**
     * 养护中（默认活跃态）
     */
    ACTIVE("active"),

    /**
     * 已采用（已转正到作品/设定/伏笔/大纲）
     */
    USED("used"),

    /**
     * 已归档
     */
    ARCHIVED("archived");

    /**
     * 持久化小写编码
     */
    private final String code;

    /**
     * 构造状态枚举项
     *
     * @param code 数据库与接口编码
     */
    IdeaStatus(String code) {
        this.code = code;
    }

    /**
     * 获取持久化编码
     *
     * @return 状态编码
     */
    public String getCode() {
        return code;
    }

    /**
     * 校验状态编码是否合法
     *
     * @param code 待校验编码
     * @return true 表示合法
     */
    public static boolean isValid(String code) {
        return Arrays.stream(values()).anyMatch(item -> item.code.equals(code));
    }
}
