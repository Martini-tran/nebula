package com.nebula.scribe.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;

/**
 * 伏笔重要度枚举
 * 1. 决定未回收伏笔在写作上下文装配时的排序优先级（high > medium > low）
 * 2. 提供接口入参合法性校验
 *
 * @date: 2026-12-26 18:05:00
 * @author xiangqian
 */
@Getter
@RequiredArgsConstructor
public enum ForeshadowingPriority {

    /**
     * 高优先级（核心主线大坑）
     */
    HIGH("high", 1),

    /**
     * 中优先级（常规支线与人物伏笔）
     */
    MEDIUM("medium", 2),

    /**
     * 低优先级（彩蛋与氛围细节）
     */
    LOW("low", 3);

    /**
     * 持久化及接口传输编码
     */
    private final String code;

    /**
     * 排序权重（越小越靠前）
     */
    private final int weight;

    /**
     * 校验重要度编码是否合法
     *
     * @param code 待校验编码
     * @return 是否合法
     */
    public static boolean isValid(String code) {
        return code != null && Arrays.stream(values()).anyMatch(v -> v.code.equals(code));
    }

    /**
     * 获取编码对应的排序权重，未知编码默认返回中优先级权重
     *
     * @param code 重要度编码
     * @return 排序权重
     */
    public static int weightOf(String code) {
        return Arrays.stream(values())
                .filter(v -> v.code.equals(code))
                .mapToInt(ForeshadowingPriority::getWeight)
                .findFirst()
                .orElse(MEDIUM.weight);
    }
}
