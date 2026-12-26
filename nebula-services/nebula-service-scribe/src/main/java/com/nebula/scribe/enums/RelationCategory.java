package com.nebula.scribe.enums;

import java.util.Arrays;

/**
 * 人物与设定关系类别枚举
 * 1. 定义图谱关系边的合法语义类别编码，取值与前端 {@code RelationCategory} 一一对应
 * 2. 提供关系类别入参合法性校验能力
 *
 * @date: 2026-12-26 17:18:00
 * @author xiangqian
 */
public enum RelationCategory {

    /**
     * 同盟 / 信任关系
     */
    ALLY("ally"),

    /**
     * 敌对 / 冲突关系
     */
    RIVAL("rival"),

    /**
     * 隐秘 / 伏笔关系
     */
    SECRET("secret"),

    /**
     * 归属 / 持有关系
     */
    BELONG("belong"),

    /**
     * 其他一般关联
     */
    OTHER("other");

    /**
     * 落库及接口传输使用的小写编码
     */
    private final String code;

    /**
     * 构造关系类别枚举项
     *
     * @param code 类别小写编码
     */
    RelationCategory(String code) {
        this.code = code;
    }

    /**
     * 获取关系类别编码
     *
     * @return 类别小写编码
     */
    public String getCode() {
        return code;
    }

    /**
     * 校验给定编码是否为合法的关系类别
     *
     * @param code 待校验的关系类别编码
     * @return 合法返回 true，否则返回 false
     */
    public static boolean isValid(String code) {
        return Arrays.stream(values()).anyMatch(c -> c.code.equals(code));
    }
}
