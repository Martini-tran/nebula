package com.nebula.scribe.enums;

import java.util.Arrays;

/**
 * 故事时间线轨道分类枚举
 * 1. 定义故事编年事件所属的故事线类型，取值与前端 {@code TimelineTrack} 一一对应
 * 2. 提供故事线入参合法性校验能力
 *
 * @date: 2026-12-26 17:18:00
 * @author xiangqian
 */
public enum TimelineTrack {

    /**
     * 主线剧情
     */
    MAIN("main"),

    /**
     * 支线剧情
     */
    SUB("sub"),

    /**
     * 暗线伏笔
     */
    HIDDEN("hidden"),

    /**
     * 回忆 / 闪回
     */
    FLASHBACK("flashback");

    /**
     * 落库及接口传输使用的小写编码
     */
    private final String code;

    /**
     * 构造故事线枚举项
     *
     * @param code 故事线小写编码
     */
    TimelineTrack(String code) {
        this.code = code;
    }

    /**
     * 获取故事线编码
     *
     * @return 故事线小写编码
     */
    public String getCode() {
        return code;
    }

    /**
     * 校验给定编码是否为合法的故事线类型
     *
     * @param code 待校验的故事线编码
     * @return 合法返回 true，否则返回 false
     */
    public static boolean isValid(String code) {
        return Arrays.stream(values()).anyMatch(t -> t.code.equals(code));
    }
}
