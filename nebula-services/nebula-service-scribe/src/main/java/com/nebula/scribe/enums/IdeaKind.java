package com.nebula.scribe.enums;

import java.util.Arrays;

/**
 * 灵感类型枚举
 * 1. 定义灵感池条目的轻量化分类编码，与前端 {@code IdeaKind} 保持一一对应
 * 2. 提供合法性校验与基于正文的自动归类能力，支撑零摩擦捕获
 *
 * @date: 2026-12-31 15:38:00
 * @author xiangqian
 */
public enum IdeaKind {

    /**
     * 开书脑洞（题材/核心冲突/整体构想）
     */
    PREMISE("premise"),

    /**
     * 情节与桥段
     */
    PLOT("plot"),

    /**
     * 人物火花
     */
    CHARACTER("character"),

    /**
     * 台词与金句
     */
    DIALOGUE("dialogue"),

    /**
     * 世界观与规则设定
     */
    WORLD("world"),

    /**
     * 创作随笔与备忘
     */
    MEMO("memo");

    /**
     * 持久化小写编码
     */
    private final String code;

    /**
     * 构造灵感类型枚举项
     *
     * @param code 数据库与接口使用的编码
     */
    IdeaKind(String code) {
        this.code = code;
    }

    /**
     * 获取持久化编码
     *
     * @return 类型编码
     */
    public String getCode() {
        return code;
    }

    /**
     * 校验编码是否为合法灵感类型
     *
     * @param code 待校验编码
     * @return true 表示合法
     */
    public static boolean isValid(String code) {
        return Arrays.stream(values()).anyMatch(item -> item.code.equals(code));
    }

    /**
     * 依据正文特征粗略推断灵感类型，用于零摩擦捕获未显式指定分类时的默认值
     *
     * @param content 灵感正文
     * @return 推断出的类型编码
     */
    public static String inferFromContent(String content) {
        if (content == null) {
            return PLOT.code;
        }
        String text = content.trim();
        if (text.startsWith("「") || text.startsWith("“") || text.startsWith("\"")
                || text.contains("他说") || text.contains("她说") || text.contains("问道") || text.contains("冷笑")) {
            return DIALOGUE.code;
        }
        if (text.contains("主角") || text.contains("反派") || text.contains("性格")
                || text.contains("人设") || text.contains("反差")) {
            return CHARACTER.code;
        }
        if (text.contains("规则") || text.contains("体系") || text.contains("设定")
                || text.contains("世界观") || text.contains("宗门") || text.contains("境界")) {
            return WORLD.code;
        }
        if (text.contains("大纲") || text.contains("题材") || text.contains("群像")
                || text.contains("双主角") || text.contains("开书") || text.contains("脑洞")) {
            return PREMISE.code;
        }
        if (text.contains("提醒") || text.contains("备忘") || text.contains("字数") || text.contains("写法")) {
            return MEMO.code;
        }
        return PLOT.code;
    }
}
