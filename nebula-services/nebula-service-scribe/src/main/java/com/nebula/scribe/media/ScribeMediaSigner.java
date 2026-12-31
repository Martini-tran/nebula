package com.nebula.scribe.media;

import com.nebula.common.media.sign.HmacMediaSigner;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 写作台二进制媒体直链签名工具
 * 1. 基于公共 {@link HmacMediaSigner} 为定妆参考图与分镜抽卡首帧生成带 HMAC-SHA256 签名的可缓存直链
 * 2. 支持恒定时间验签及从签名直链反向解析图片/抽卡主键，供保存回写与图生图参考图无感还原
 *
 * @date: 2026-12-27 00:24:00
 * @author xiangqian
 */
@Component
public class ScribeMediaSigner {

    /**
     * 匹配站内定妆图签名直链的正则（兼容带 /api 前缀与不带前缀两种路径）
     */
    private static final Pattern CASTING_MEDIA_URL_PATTERN =
            Pattern.compile("^(?:/api)?/scribe/media/casting/(\\d+)\\?sig=([0-9a-fA-F]{16,64})$");

    /**
     * 匹配站内分镜抽卡首帧签名直链的正则（兼容带 /api 前缀与不带前缀两种路径）
     */
    private static final Pattern STORYBOARD_TAKE_URL_PATTERN =
            Pattern.compile("^(?:/api)?/scribe/media/storyboard/(\\d+)\\?(.+)$");

    /**
     * 底层公共 HMAC-SHA256 签名器
     */
    private final HmacMediaSigner hmacSigner;

    /**
     * 构造默认签名器（单测或默认配置回退）
     */
    public ScribeMediaSigner() {
        this(HmacMediaSigner.DEFAULT_SECRET);
    }

    /**
     * 构造签名器
     *
     * @param secret 配置密钥
     */
    @Autowired
    public ScribeMediaSigner(
            @Value("${nebula.security.api-key.secret:" + HmacMediaSigner.DEFAULT_SECRET + "}") String secret) {
        this.hmacSigner = new HmacMediaSigner(secret);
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
        return hmacSigner.sign("scribe:casting:" + imageId);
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
        return hmacSigner.verify("scribe:casting:" + imageId, sig);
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
     * 为分镜镜头的单条抽卡首帧生成签名串
     *
     * @param shotId 镜头主键ID
     * @param takeId 抽卡版本ID
     * @return 24 位小写十六进制签名
     */
    public String signShotTake(Long shotId, String takeId) {
        if (shotId == null || !StringUtils.hasText(takeId)) {
            return "";
        }
        return hmacSigner.sign("scribe:shot-take:" + shotId + ":" + takeId.trim());
    }

    /**
     * 组装浏览器可直接加载与强缓存的分镜抽卡首帧签名直链
     *
     * @param shotId 镜头主键ID
     * @param takeId 抽卡版本ID
     * @return 带签名的站内相对 URL
     */
    public String shotTakeUrl(Long shotId, String takeId) {
        String cleanTakeId = takeId == null ? "" : takeId.trim();
        String encodedTakeId = URLEncoder.encode(cleanTakeId, StandardCharsets.UTF_8);
        return "/api/scribe/media/storyboard/" + shotId + "?takeId=" + encodedTakeId
                + "&sig=" + signShotTake(shotId, cleanTakeId);
    }

    /**
     * 校验分镜抽卡首帧直链签名是否合法（恒定时间比较防时序攻击）
     *
     * @param shotId 镜头主键ID
     * @param takeId 抽卡版本ID
     * @param sig    请求携带签名
     * @return 校验是否通过
     */
    public boolean verifyShotTake(Long shotId, String takeId, String sig) {
        if (shotId == null || !StringUtils.hasText(takeId) || !StringUtils.hasText(sig)) {
            return false;
        }
        return hmacSigner.verify("scribe:shot-take:" + shotId + ":" + takeId.trim(), sig);
    }

    /**
     * 若传入地址为合法的站内分镜抽卡首帧签名直链，则解析并验签返回镜头与版本定位引用
     *
     * @param url 图片地址
     * @return 验证通过的引用对象；非站内签名直链或验签失败返回 null
     */
    public ShotTakeRef extractVerifiedShotTake(String url) {
        if (!StringUtils.hasText(url)) {
            return null;
        }
        Matcher matcher = STORYBOARD_TAKE_URL_PATTERN.matcher(url.trim());
        if (!matcher.matches()) {
            return null;
        }
        Long shotId;
        try {
            shotId = Long.valueOf(matcher.group(1));
        } catch (NumberFormatException e) {
            return null;
        }
        String query = matcher.group(2);
        String takeId = null;
        String sig = null;
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = pair.substring(0, eq);
            String val = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            if ("takeId".equals(key)) {
                takeId = val;
            } else if ("sig".equals(key)) {
                sig = val;
            }
        }
        if (!verifyShotTake(shotId, takeId, sig)) {
            return null;
        }
        return new ShotTakeRef(shotId, takeId.trim());
    }

    /**
     * 分镜抽卡首帧签名直链解析结果
     * 1. 携带经过 HMAC 验签通过的镜头主键与抽卡版本ID，用于保存回写与图生图参考图还原
     *
     * @param shotId 镜头主键ID
     * @param takeId 抽卡版本ID
     * @date: 2026-12-27 23:18:00
     * @author xiangqian
     */
    public record ShotTakeRef(
            /**
             * 镜头主键ID
             */
            Long shotId,
            /**
             * 抽卡版本ID
             */
            String takeId
    ) {
    }
}
