package com.nebula.scribe.media;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 写作台二进制媒体直链签名工具
 * 1. 为定妆参考图等站内二进制图片生成带 HMAC-SHA256 签名的可缓存直链，避免列表接口传输 MB 级 Base64
 * 2. 支持恒定时间验签及从签名直链反向解析图片主键，供图生图参考图无感还原
 *
 * @date: 2026-12-27 00:24:00
 * @author xiangqian
 */
@Component
public class ScribeMediaSigner {

    /**
     * 签名截断长度（24 位十六进制 = 96 bit，兼顾短链美观与不可猜解性）
     */
    private static final int SIG_HEX_LEN = 24;

    /**
     * 匹配站内定妆图签名直链的正则（兼容带 /api 前缀与不带前缀两种路径）
     */
    private static final Pattern CASTING_MEDIA_URL_PATTERN =
            Pattern.compile("^(?:/api)?/scribe/media/casting/(\\d+)\\?sig=([0-9a-fA-F]{16,64})$");

    /**
     * HMAC 密钥（复用 API Key 配置密钥，不额外引入部署变量）
     */
    private final byte[] secretBytes;

    /**
     * 构造默认签名器（单测或默认配置回退）
     */
    public ScribeMediaSigner() {
        this("nebula-ai-profile-default-secret");
    }

    /**
     * 构造签名器
     *
     * @param secret 配置密钥
     */
    @Autowired
    public ScribeMediaSigner(
            @Value("${nebula.security.api-key.secret:nebula-ai-profile-default-secret}") String secret) {
        String key = StringUtils.hasText(secret) ? secret.trim() : "nebula-ai-profile-default-secret";
        this.secretBytes = key.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * 为定妆参考图生成签名串
     *
     * @param imageId 参考图主键ID
     * @return 24 位小写十六进制签名
     */
    public String signCastingImage(Long imageId) {
        if (imageId == null) {
            return "";
        }
        return hmacHex("scribe:casting:" + imageId);
    }

    /**
     * 组装浏览器可直接加载与缓存的定妆图签名直链
     *
     * @param imageId 参考图主键ID
     * @return 带签名的站内相对 URL
     */
    public String castingImageUrl(Long imageId) {
        return "/api/scribe/media/casting/" + imageId + "?sig=" + signCastingImage(imageId);
    }

    /**
     * 校验定妆图直链签名是否合法（恒定时间比较防时序攻击）
     *
     * @param imageId 参考图主键ID
     * @param sig     请求携带签名
     * @return 校验是否通过
     */
    public boolean verifyCastingImage(Long imageId, String sig) {
        if (imageId == null || !StringUtils.hasText(sig)) {
            return false;
        }
        String expected = signCastingImage(imageId);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                sig.trim().toLowerCase().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 若传入地址为合法的站内定妆图签名直链，则解析并验签返回参考图主键ID
     *
     * @param url 图片地址
     * @return 验证通过的图片 ID；非站内签名直链或验签失败返回 null
     */
    public Long extractVerifiedCastingImageId(String url) {
        if (!StringUtils.hasText(url)) {
            return null;
        }
        Matcher matcher = CASTING_MEDIA_URL_PATTERN.matcher(url.trim());
        if (!matcher.matches()) {
            return null;
        }
        try {
            Long id = Long.valueOf(matcher.group(1));
            return verifyCastingImage(id, matcher.group(2)) ? id : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 计算 HMAC-SHA256 十六进制摘要并截取前 {@link #SIG_HEX_LEN} 位
     *
     * @param payload 待签名文本
     * @return 十六进制签名
     */
    private String hmacHex(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretBytes, "HmacSHA256"));
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, SIG_HEX_LEN);
        } catch (Exception e) {
            throw new IllegalStateException("初始化 HMAC-SHA256 签名失败", e);
        }
    }
}
