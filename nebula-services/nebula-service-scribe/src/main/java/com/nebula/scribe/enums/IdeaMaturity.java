package com.nebula.scribe.enums;

import java.util.Arrays;

/**
 * 灵感四级成熟度枚举
 * 1. 定义「种子 → 线索 → 场景 → 可写」演进阶段，衡量想法离落笔成章的距离
 * 2. 提供合法性校验与推进下一成熟度的流转方法
 *
 * @date: 2026-12-31 15:38:00
 * @author xiangqian
 */
public enum IdeaMaturity {

    /**
     * 一级：种子（一句话闪念）
     */
    SEED("seed"),

    /**
     * 二级：线索（补全人物/动机/冲突）
     */
    CLUE("clue"),

    /**
     * 三级：场景（形成具体画面与反转）
     */
    SCENE("scene"),

    /**
     * 四级：可写（可直接转正建书或入章）
     */
    READY("ready");

    /**
     * 持久化小写编码
     */
    private final String code;

    /**
     * 构造成熟度枚举项
     *
     * @param code 数据库与接口编码
     */
    IdeaMaturity(String code) {
        this.code = code;
    }

    /**
     * 获取持久化编码
     *
     * @return 成熟度编码
     */
    public String getCode() {
        return code;
    }

    /**
     * 校验成熟度编码是否合法
     *
     * @param code 待校验编码
     * @return true 表示合法
     */
    public static boolean isValid(String code) {
        return Arrays.stream(values()).anyMatch(item -> item.code.equals(code));
    }

    /**
     * 返回推进一级后的成熟度编码；若已为最高级 {@code ready} 则保持不变
     *
     * @param currentCode 当前成熟度编码
     * @return 推进后的成熟度编码
     */
    public static String nextCode(String currentCode) {
        IdeaMaturity[] all = values();
        for (int i = 0; i < all.length; i++) {
            if (all[i].code.equals(currentCode)) {
                return all[Math.min(i + 1, all.length - 1)].code;
            }
        }
        return CLUE.code;
    }
}
