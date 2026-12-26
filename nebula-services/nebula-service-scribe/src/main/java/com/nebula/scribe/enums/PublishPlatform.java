package com.nebula.scribe.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;

/**
 * 短剧发行平台枚举
 * 1. 覆盖主流国内及出海短剧发行渠道：红果、抖音、微信视频号、快手、B站与出海平台
 * 2. 提供平台编码合法性校验
 *
 * @date: 2026-12-26 17:32:00
 * @author xiangqian
 */
@Getter
@RequiredArgsConstructor
public enum PublishPlatform {

    /**
     * 红果短剧
     */
    HONGGUO("hongguo"),

    /**
     * 抖音短剧
     */
    DOUYIN("douyin"),

    /**
     * 微信视频号 / 小程序
     */
    WECHAT_CHANNELS("wechat_channels"),

    /**
     * 快手星芒短剧
     */
    KUAISHOU("kuaishou"),

    /**
     * B站 / 漫剧频道
     */
    BILIBILI("bilibili"),

    /**
     * 出海平台（TikTok / ReelShort）
     */
    OVERSEAS("overseas");

    /**
     * 持久化及接口传输编码
     */
    private final String code;

    /**
     * 校验编码是否为受支持的发行平台
     *
     * @param code 待校验平台编码
     * @return 是否合法
     */
    public static boolean isValid(String code) {
        return code != null && Arrays.stream(values()).anyMatch(v -> v.code.equals(code));
    }
}
