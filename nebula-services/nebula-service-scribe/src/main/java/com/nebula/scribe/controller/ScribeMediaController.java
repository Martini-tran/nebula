package com.nebula.scribe.controller;

import com.nebula.scribe.entity.ScribeCastingImage;
import com.nebula.scribe.mapper.ScribeCastingImageMapper;
import com.nebula.scribe.media.ScribeMediaSigner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 写作台二进制媒体直出控制器
 * 1. 按 HMAC-SHA256 签名直出定妆参考图二进制流，避免列表 JSON 反复传输数 MB Base64 拖慢页面加载
 * 2. 内置轻量进程内 LRU 缓存与浏览器 7 天强缓存头（{@code immutable}），二次访问毫秒级响应
 *
 * @date: 2026-12-27 00:24:00
 * @author xiangqian
 */
@Slf4j
@RestController
@RequestMapping("/media")
@RequiredArgsConstructor
public class ScribeMediaController {

    /**
     * 进程内图片二进制缓存最大条目数（防大内存占用）
     */
    private static final int MAX_CACHE_ENTRIES = 64;

    /**
     * 定妆参考图数据访问接口
     */
    private final ScribeCastingImageMapper castingImageMapper;

    /**
     * 媒体直链签名校验工具
     */
    private final ScribeMediaSigner mediaSigner;

    /**
     * 有界线程安全 LRU 缓存（key 为 imageId）
     */
    private final Map<Long, CachedBinary> cache = Collections.synchronizedMap(
            new LinkedHashMap<>(MAX_CACHE_ENTRIES + 1, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Long, CachedBinary> eldest) {
                    return size() > MAX_CACHE_ENTRIES;
                }
            });

    /**
     * 按签名直出单张定妆参考图二进制内容
     *
     * @param imageId 参考图ID
     * @param sig     HMAC-SHA256 签名
     * @return 二进制图片响应或 403/404
     */
    @GetMapping("/casting/{imageId}")
    public ResponseEntity<byte[]> getCastingImage(@PathVariable Long imageId,
                                                  @RequestParam(value = "sig", required = false) String sig) {
        if (!mediaSigner.verifyCastingImage(imageId, sig)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        CachedBinary cached = cache.get(imageId);
        if (cached == null) {
            ScribeCastingImage entity = castingImageMapper.selectById(imageId);
            if (entity == null || !StringUtils.hasText(entity.getUrl())) {
                return ResponseEntity.notFound().build();
            }
            cached = decodeDataUri(entity.getUrl());
            if (cached == null) {
                return ResponseEntity.notFound().build();
            }
            cache.put(imageId, cached);
        }

        return ResponseEntity.ok()
                .contentType(cached.mediaType())
                .cacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePrivate().immutable())
                .eTag("\"casting-" + imageId + "-" + cached.bytes().length + "\"")
                .body(cached.bytes());
    }

    /**
     * 解码 DataURI 为二进制字节与对应 MediaType
     *
     * @param dataUri data:image/...;base64,... 字符串
     * @return 缓存对象或 null
     */
    private static CachedBinary decodeDataUri(String dataUri) {
        String trimmed = dataUri.trim();
        if (!trimmed.startsWith("data:")) {
            return null;
        }
        int commaIdx = trimmed.indexOf(',');
        if (commaIdx < 0) {
            return null;
        }
        String meta = trimmed.substring(5, commaIdx);
        String mime = meta.contains(";") ? meta.substring(0, meta.indexOf(';')).trim() : "image/png";
        String base64Body = trimmed.substring(commaIdx + 1).replaceAll("\\s+", "");
        try {
            byte[] bytes = Base64.getDecoder().decode(base64Body);
            MediaType mediaType = MediaType.parseMediaType(StringUtils.hasText(mime) ? mime : "image/png");
            return new CachedBinary(bytes, mediaType);
        } catch (Exception e) {
            log.warn("解码定妆参考图 DataURI 失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 进程内二进制图片缓存条目
     * 1. 绑定解码后的字节数组与 MIME 类型
     *
     * @param bytes     图片原始字节
     * @param mediaType 响应 Content-Type
     * @date: 2026-12-27 00:24:00
     * @author xiangqian
     */
    private record CachedBinary(
            /**
             * 图片原始字节
             */
            byte[] bytes,
            /**
             * 响应 Content-Type
             */
            MediaType mediaType
    ) {
    }
}
