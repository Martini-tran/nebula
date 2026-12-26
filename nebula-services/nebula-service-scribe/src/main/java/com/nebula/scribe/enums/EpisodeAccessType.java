package com.nebula.scribe.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;

/**
 * 剧集商业化解锁策略枚举
 * 1. 定义单集面向观众的观看门槛：免费引流、广告解锁、付费卡点
 * 2. 提供接口入参合法性校验
 *
 * @date: 2026-12-26 17:32:00
 * @author xiangqian
 */
@Getter
@RequiredArgsConstructor
public enum EpisodeAccessType {

    /**
     * 免费引流
     */
    FREE("free"),

    /**
     * 广告解锁
     */
    AD_UNLOCK("ad_unlock"),

    /**
     * 付费卡点
     */
    PAID("paid");

    /**
     * 持久化及接口传输编码
     */
    private final String code;

    /**
     * 校验编码是否为合法的解锁策略
     *
     * @param code 待校验编码
     * @return 是否合法
     */
    public static boolean isValid(String code) {
        return code != null && Arrays.stream(values()).anyMatch(v -> v.code.equals(code));
    }
}
