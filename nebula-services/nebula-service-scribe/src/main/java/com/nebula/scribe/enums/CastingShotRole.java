package com.nebula.scribe.enums;

import java.util.Arrays;

/**
 * 视觉定妆参考图镜头视角枚举
 * 1. 定义人物、场景、道具定妆参考图的合法视角编码，与前端 {@code ShotRole} 对齐
 * 2. 提供视角编码入参校验
 *
 * @date: 2026-12-26 17:23:00
 * @author xiangqian
 */
public enum CastingShotRole {

    /**
     * 正面特写
     */
    FRONT("front"),

    /**
     * 三视图
     */
    TURNAROUND("turnaround"),

    /**
     * 全身定妆
     */
    FULL_BODY("full_body"),

    /**
     * 侧颜或半身
     */
    PROFILE("profile"),

    /**
     * 神态表情
     */
    EXPRESSION("expression"),

    /**
     * 动作或剧照
     */
    ACTION("action"),

    /**
     * 空间全景（场景定妆）
     */
    ESTABLISHING("establishing"),

    /**
     * 时间与光影氛围（场景/道具定妆）
     */
    LIGHTING("lighting"),

    /**
     * 局部纹样与微距特写（道具/场景定妆）
     */
    DETAIL("detail"),

    /**
     * 其他补充参考
     */
    OTHER("other");

    /**
     * 落库及接口传输编码
     */
    private final String code;

    /**
     * 构造参考视角枚举项
     *
     * @param code 视角编码
     */
    CastingShotRole(String code) {
        this.code = code;
    }

    /**
     * 获取视角编码
     *
     * @return 视角小写编码
     */
    public String getCode() {
        return code;
    }

    /**
     * 判断编码是否为合法视角
     *
     * @param code 待校验编码
     * @return 合法返回 true，否则返回 false
     */
    public static boolean isValid(String code) {
        return Arrays.stream(values()).anyMatch(r -> r.code.equals(code));
    }
}
