package com.nebula.common.media.sign;

import org.springframework.util.StringUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;

/**
 * 通用 HMAC-SHA256 媒体直链签名器
 * 1. 为站内图片、视频等二进制直出端点提供防篡改的短签名摘要（默认 24 位十六进制 = 96 bit）
 * 2. 使用恒定时间字节比较防时序侧信道攻击，可供短剧、电商等所有业务服务直接复用
 *
 * @date: 2026-12-31 09:56:00
 * @author xiangqian
 */
public class HmacMediaSigner {

    /**
     * 默认签名截断长度（24 位十六进制 = 96 bit）
     */
    public static final int DEFAULT_SIG_HEX_LEN = 24;

    /**
     * 默认兜底密钥（未显式配置密钥时使用）
     */
    public static final String DEFAULT_SECRET = "nebula-ai-profile-default-secret";

    /**
     * HMAC-SHA256 密钥字节数组
     */
    private final byte[] secretBytes;

    /**
     * 签名截断长度（合法区间 16 ~ 64）
     */
    private final int sigHexLen;

    /**
     * 使用默认密钥构造签名器
     */
    public HmacMediaSigner() {
        this(DEFAULT_SECRET, DEFAULT_SIG_HEX_LEN);
    }

    /**
     * 使用指定密钥与默认长度构造签名器
     *
     * @param secret 配置密钥（为空时回退默认密钥）
     */
    public HmacMediaSigner(String secret) {
        this(secret, DEFAULT_SIG_HEX_LEN);
    }

    /**
     * 使用指定密钥与签名长度构造签名器
     *
     * @param secret    配置密钥
     * @param sigHexLen 截断十六进制长度（16 ~ 64）
     */
    public HmacMediaSigner(String secret, int sigHexLen) {
        String key = StringUtils.hasText(secret) ? secret.trim() : DEFAULT_SECRET;
        this.secretBytes = key.getBytes(StandardCharsets.UTF_8);
        this.sigHexLen = Math.max(16, Math.min(64, sigHexLen));
    }

    /**
     * 对指定业务载荷生成小写十六进制 HMAC-SHA256 签名
     *
     * @param payload 待签名业务载荷（如 {@code scribe:casting:101}）
     * @return 小写十六进制签名串；载荷为空返回空字符串
     */
    public String sign(String payload) {
        if (!StringUtils.hasText(payload)) {
            return "";
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretBytes, "HmacSHA256"));
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, sigHexLen);
        } catch (Exception e) {
            throw new IllegalStateException("初始化 HMAC-SHA256 签名失败", e);
        }
    }

    /**
     * 以恒定时间校验签名是否与载荷匹配
     *
     * @param payload 待校验业务载荷
     * @param sig     请求携带签名
     * @return true 表示签名合法
     */
    public boolean verify(String payload, String sig) {
        if (!StringUtils.hasText(payload) || !StringUtils.hasText(sig)) {
            return false;
        }
        String expected = sign(payload);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                sig.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
    }
}
