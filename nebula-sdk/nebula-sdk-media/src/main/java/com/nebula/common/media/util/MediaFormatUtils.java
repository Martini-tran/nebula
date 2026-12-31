package com.nebula.common.media.util;

import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.exception.BizException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.StringUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 媒体二进制探测、图像处理与安全校验工具类
 * 1. 基于文件魔数识别图片（PNG/JPEG/WebP/GIF）与视频（MP4/WebM/MOV）真实 MIME 及像素尺寸
 * 2. 提供公网 URL SSRF 校验、DataURI 解码、大体积无损 PNG 自动转高清 JPEG 压缩以及七牛云上传凭证签名
 *
 * @date: 2026-12-31 09:56:00
 * @author xiangqian
 */
public final class MediaFormatUtils {

    /**
     * 日志记录器
     */
    private static final Logger log = LoggerFactory.getLogger(MediaFormatUtils.class);

    /**
     * 允许的图片 MIME 白名单
     */
    public static final Set<String> IMAGE_MIMES = Set.of(
            "image/jpeg", "image/png", "image/webp", "image/gif");

    /**
     * 允许的视频 MIME 白名单
     */
    public static final Set<String> VIDEO_MIMES = Set.of(
            "video/mp4", "video/webm", "video/quicktime");

    /**
     * MIME 到标准文件扩展名映射
     */
    public static final Map<String, String> MIME_TO_EXT = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp",
            "image/gif", "gif",
            "video/mp4", "mp4",
            "video/webm", "webm",
            "video/quicktime", "mov");

    /**
     * 七牛云常用区域编码到默认上传域名映射
     */
    public static final Map<String, String> QINIU_REGION_UPLOAD_HOSTS = Map.of(
            "z0", "https://up-z0.qiniup.com",
            "cn-east-2", "https://up-cn-east-2.qiniup.com",
            "z1", "https://up-z1.qiniup.com",
            "z2", "https://up-z2.qiniup.com",
            "na0", "https://up-na0.qiniup.com",
            "as0", "https://up-as0.qiniup.com"
    );

    /**
     * 禁止实例化工具类
     */
    private MediaFormatUtils() {
    }

    /**
     * 基于文件魔数优先识别真实图片/视频 MIME，并结合声明与后缀校验白名单
     *
     * @param header       文件头部字节
     * @param len          有效头部长度
     * @param declaredMime 声明的 Content-Type
     * @param fileName     文件名
     * @return 白名单内的标准 MIME 类型
     */
    public static String resolveMimeType(byte[] header, int len, String declaredMime, String fileName) {
        String sniffed = sniffMagicMime(header, len);
        if (sniffed != null) {
            return sniffed;
        }
        String normalizedDeclared = normalizeMime(declaredMime);
        if (normalizedDeclared != null && (IMAGE_MIMES.contains(normalizedDeclared) || VIDEO_MIMES.contains(normalizedDeclared))) {
            return normalizedDeclared;
        }
        String byExt = mimeFromFileName(fileName);
        if (byExt != null) {
            return byExt;
        }
        throw new BizException(HttpStatus.BAD_REQUEST,
                "不支持的媒体格式，仅支持图片（JPEG/PNG/WebP/GIF）与视频（MP4/WebM/MOV）");
    }

    /**
     * 通过文件头部魔数探测图片或视频类型
     *
     * @param b   头部字节数组
     * @param len 有效字节数
     * @return 识别出的 MIME，无法识别返回 null
     */
    public static String sniffMagicMime(byte[] b, int len) {
        if (b == null || len < 4) {
            return null;
        }
        if (len >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47) {
            return "image/png";
        }
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (len >= 6 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8') {
            return "image/gif";
        }
        if (len >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        if ((b[0] & 0xFF) == 0x1A && (b[1] & 0xFF) == 0x45 && (b[2] & 0xFF) == 0xDF && (b[3] & 0xFF) == 0xA3) {
            return "video/webm";
        }
        if (len >= 12 && b[4] == 'f' && b[5] == 't' && b[6] == 'y' && b[7] == 'p') {
            String brand = new String(b, 8, 4, StandardCharsets.US_ASCII);
            if ("qt  ".equals(brand)) {
                return "video/quicktime";
            }
            return "video/mp4";
        }
        return null;
    }

    /**
     * 仅针对图片字节识别真实 MIME，无法识别时回退指定值
     *
     * @param bytes    图片字节数组
     * @param fallback 兜底 MIME 类型
     * @return 图片 MIME 类型
     */
    public static String detectImageMimeType(byte[] bytes, String fallback) {
        if (bytes == null || bytes.length < 3) {
            return fallback;
        }
        String sniffed = sniffMagicMime(bytes, Math.min(bytes.length, 16));
        if (sniffed != null && IMAGE_MIMES.contains(sniffed)) {
            return sniffed;
        }
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        return fallback;
    }

    /**
     * 根据 MIME 归类为 image 或 video
     *
     * @param mimeType MIME 类型
     * @return image 或 video
     */
    public static String resolveMediaKind(String mimeType) {
        if (IMAGE_MIMES.contains(mimeType)) {
            return "image";
        }
        if (VIDEO_MIMES.contains(mimeType)) {
            return "video";
        }
        throw new BizException(HttpStatus.BAD_REQUEST, "不支持的媒体 MIME 类型: " + mimeType);
    }

    /**
     * 将 MIME 类型映射为文件扩展名
     *
     * @param mimeType MIME 类型
     * @return 扩展名（不含点号）
     */
    public static String extensionOf(String mimeType) {
        if (!StringUtils.hasText(mimeType)) {
            return "bin";
        }
        return MIME_TO_EXT.getOrDefault(mimeType.trim().toLowerCase(Locale.ROOT), "bin");
    }

    /**
     * 规范化 MIME 字符串
     *
     * @param raw 原始 Content-Type
     * @return 小写标准 MIME 或 null
     */
    public static String normalizeMime(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String ct = raw.trim().toLowerCase(Locale.ROOT);
        int semi = ct.indexOf(';');
        if (semi >= 0) {
            ct = ct.substring(0, semi).trim();
        }
        if ("image/jpg".equals(ct)) {
            return "image/jpeg";
        }
        return ct;
    }

    /**
     * 按扩展名回退推断媒体 MIME 类型
     *
     * @param fileName 文件名
     * @return MIME 类型或 null
     */
    public static String mimeFromFileName(String fileName) {
        if (!StringUtils.hasText(fileName)) {
            return null;
        }
        String lower = fileName.trim().toLowerCase(Locale.ROOT);
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".webp")) {
            return "image/webp";
        }
        if (lower.endsWith(".gif")) {
            return "image/gif";
        }
        if (lower.endsWith(".mp4") || lower.endsWith(".m4v")) {
            return "video/mp4";
        }
        if (lower.endsWith(".webm")) {
            return "video/webm";
        }
        if (lower.endsWith(".mov")) {
            return "video/quicktime";
        }
        return null;
    }

    /**
     * 从 PNG 或 JPEG 字节头解析像素宽高，不依赖 AWT 图形环境
     *
     * @param bytes 图片字节数组
     * @return [width, height] 或 null
     */
    public static int[] detectImageDimensions(byte[] bytes) {
        if (bytes == null || bytes.length < 24) {
            return null;
        }
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47) {
            int w = ((bytes[16] & 0xFF) << 24) | ((bytes[17] & 0xFF) << 16)
                    | ((bytes[18] & 0xFF) << 8) | (bytes[19] & 0xFF);
            int h = ((bytes[20] & 0xFF) << 24) | ((bytes[21] & 0xFF) << 16)
                    | ((bytes[22] & 0xFF) << 8) | (bytes[23] & 0xFF);
            return (w > 0 && h > 0) ? new int[]{w, h} : null;
        }
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8) {
            int pos = 2;
            while (pos + 9 < bytes.length) {
                if ((bytes[pos] & 0xFF) != 0xFF) {
                    break;
                }
                int marker = bytes[pos + 1] & 0xFF;
                if (marker == 0xD9 || marker == 0xDA) {
                    break;
                }
                int segLen = ((bytes[pos + 2] & 0xFF) << 8) | (bytes[pos + 3] & 0xFF);
                if (segLen < 2 || pos + 2 + segLen > bytes.length) {
                    break;
                }
                if (marker == 0xC0 || marker == 0xC1 || marker == 0xC2) {
                    int h = ((bytes[pos + 5] & 0xFF) << 8) | (bytes[pos + 6] & 0xFF);
                    int w = ((bytes[pos + 7] & 0xFF) << 8) | (bytes[pos + 8] & 0xFF);
                    return (w > 0 && h > 0) ? new int[]{w, h} : null;
                }
                pos += 2 + segLen;
            }
        }
        return null;
    }

    /**
     * 将超大无损 PNG 转码为等尺寸高清 JPEG 以显著减小网络与存储体积
     *
     * @param sourceBytes    原始图片字节
     * @param mimeType       原始 MIME 类型
     * @param thresholdBytes 触发压缩的最小字节阈值
     * @param quality        JPEG 压缩画质（0.1 ~ 1.0）
     * @return 优化后的二进制图片；未达阈值或转码失败时原样返回
     */
    public static BinaryMedia compressLargePngToJpeg(byte[] sourceBytes,
                                                     String mimeType,
                                                     int thresholdBytes,
                                                     float quality) {
        if (sourceBytes == null
                || !"image/png".equalsIgnoreCase(mimeType)
                || sourceBytes.length <= thresholdBytes) {
            return new BinaryMedia(sourceBytes, mimeType);
        }
        try {
            BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(sourceBytes));
            if (decoded == null) {
                return new BinaryMedia(sourceBytes, mimeType);
            }
            BufferedImage rgb = new BufferedImage(decoded.getWidth(), decoded.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = rgb.createGraphics();
            try {
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, decoded.getWidth(), decoded.getHeight());
                g.drawImage(decoded, 0, 0, null);
            } finally {
                g.dispose();
            }

            Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
            if (!writers.hasNext()) {
                return new BinaryMedia(sourceBytes, mimeType);
            }
            ImageWriter writer = writers.next();
            ByteArrayOutputStream baos = new ByteArrayOutputStream(131072);
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(baos)) {
                writer.setOutput(ios);
                ImageWriteParam param = writer.getDefaultWriteParam();
                if (param.canWriteCompressed()) {
                    param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    param.setCompressionQuality(quality);
                }
                writer.write(null, new IIOImage(rgb, null, null), param);
            } finally {
                writer.dispose();
            }
            byte[] jpegBytes = baos.toByteArray();
            if (jpegBytes.length > 0 && jpegBytes.length < sourceBytes.length) {
                return new BinaryMedia(jpegBytes, "image/jpeg");
            }
            return new BinaryMedia(sourceBytes, mimeType);
        } catch (Exception e) {
            log.debug("自动转码 PNG 为高清 JPEG 失败，回退原始 PNG: {}", e.getMessage());
            return new BinaryMedia(sourceBytes, mimeType);
        }
    }

    /**
     * 解码 data:image/...;base64,... 为二进制字节与真实 MIME
     *
     * @param dataUri  DataURI 字符串
     * @param maxBytes 允许的最大字节数
     * @return 解码后的二进制媒体
     */
    public static BinaryMedia decodeImageDataUri(String dataUri, int maxBytes) {
        if (!StringUtils.hasText(dataUri)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "图片 DataURI 不能为空");
        }
        int commaIdx = dataUri.indexOf(',');
        if (commaIdx < 0) {
            throw new BizException(HttpStatus.BAD_REQUEST, "图片 DataURI 格式无效");
        }
        String meta = dataUri.substring(5, commaIdx);
        String mime = meta.contains(";") ? meta.substring(0, meta.indexOf(';')).trim() : "image/png";
        String base64Body = dataUri.substring(commaIdx + 1).replaceAll("\\s+", "");
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64Body);
        } catch (IllegalArgumentException e) {
            throw new BizException(HttpStatus.BAD_REQUEST, "图片 Base64 内容解码失败");
        }
        if (bytes.length == 0 || bytes.length > maxBytes) {
            throw new BizException(HttpStatus.BAD_REQUEST,
                    "图片大小无效或超过 " + (maxBytes / (1024 * 1024)) + "MB 上限");
        }
        return new BinaryMedia(bytes, detectImageMimeType(bytes, StringUtils.hasText(mime) ? mime : "image/png"));
    }

    /**
     * 校验远端 URL 协议与公网目标主机，防止 SSRF 访问本机或内网地址
     *
     * @param rawUrl 待校验的 HTTP(S) URL
     * @return 解析后的合法 URI
     */
    public static URI validatePublicHttpUrl(String rawUrl) {
        URI uri;
        try {
            uri = URI.create(rawUrl);
        } catch (Exception e) {
            throw new BizException(HttpStatus.BAD_REQUEST, "媒体链接格式无效");
        }
        String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "仅支持 http 或 https 媒体链接");
        }
        assertSafePublicHost(uri.getHost());
        return uri;
    }

    /**
     * 校验目标主机非本机、环回、链路本地、私网或多播地址，防止 SSRF 探测
     *
     * @param host 目标主机名
     */
    public static void assertSafePublicHost(String host) {
        if (!StringUtils.hasText(host)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "媒体链接缺少有效主机名");
        }
        String lower = host.toLowerCase(Locale.ROOT);
        if ("localhost".equals(lower) || lower.endsWith(".local") || lower.endsWith(".internal")) {
            throw new BizException(HttpStatus.BAD_REQUEST, "不允许拉取本地或内网媒体地址");
        }
        try {
            for (InetAddress addr : InetAddress.getAllByName(host)) {
                if (addr.isAnyLocalAddress()
                        || addr.isLoopbackAddress()
                        || addr.isLinkLocalAddress()
                        || addr.isSiteLocalAddress()
                        || addr.isMulticastAddress()) {
                    throw new BizException(HttpStatus.BAD_REQUEST, "不允许拉取内网或受限网段媒体地址");
                }
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException(HttpStatus.BAD_REQUEST, "无法解析远端媒体主机地址");
        }
    }

    /**
     * 清洗展示用文件名，移除路径遍历字符并限制最大长度
     *
     * @param originalName 原始文件名
     * @param mimeType     MIME 类型
     * @return 安全规范化后的文件名
     */
    public static String normalizeFileName(String originalName, String mimeType) {
        String ext = extensionOf(mimeType);
        if (!StringUtils.hasText(originalName)) {
            return "media-" + UUID.randomUUID().toString().substring(0, 8) + "." + ext;
        }
        String base = originalName.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        if (slash >= 0) {
            base = base.substring(slash + 1);
        }
        base = base.replaceAll("[^a-zA-Z0-9._\\-\\u4e00-\\u9fa5]", "_");
        if (base.length() > 96) {
            base = base.substring(base.length() - 96);
        }
        return StringUtils.hasText(base) ? base : "media." + ext;
    }

    /**
     * 从 URL 路径末段提取文件名
     *
     * @param url 远端地址
     * @return 文件名或 null
     */
    public static String extractFileNameFromUrl(String url) {
        try {
            String path = URI.create(url).getPath();
            if (!StringUtils.hasText(path)) {
                return null;
            }
            int slash = path.lastIndexOf('/');
            String seg = slash >= 0 ? path.substring(slash + 1) : path;
            return StringUtils.hasText(seg) ? seg : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 去除 URL 末尾多余斜杠
     *
     * @param raw 原始 URL
     * @return 规范化后的 URL
     */
    public static String trimTrailingSlash(String raw) {
        String s = raw.trim();
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    /**
     * 生成七牛云 Kodo 标准上传凭证（HMAC-SHA1 + URL-Safe Base64）
     *
     * @param accessKey 七牛 AccessKey
     * @param secretKey 七牛 SecretKey
     * @param bucket    目标空间名
     * @param key       目标对象键
     * @return 上传凭证 Token
     */
    public static String buildQiniuUploadToken(String accessKey, String secretKey, String bucket, String key) {
        long deadline = Instant.now().getEpochSecond() + 3600L;
        String scope = bucket + ":" + key;
        String escapedScope = scope.replace("\\", "\\\\").replace("\"", "\\\"");
        String putPolicy = "{\"scope\":\"" + escapedScope + "\",\"deadline\":" + deadline + "}";
        String encodedPolicy = Base64.getUrlEncoder().encodeToString(putPolicy.getBytes(StandardCharsets.UTF_8));
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secretKey.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            byte[] sign = mac.doFinal(encodedPolicy.getBytes(StandardCharsets.UTF_8));
            String encodedSign = Base64.getUrlEncoder().encodeToString(sign);
            return accessKey + ":" + encodedSign + ":" + encodedPolicy;
        } catch (Exception e) {
            throw new IllegalStateException("生成七牛云上传凭证失败", e);
        }
    }

    /**
     * 二进制媒体内容与识别后的真实 MIME 载体
     * 1. 统一在图片转码、DataURI 解码及参考图加载场景中传递字节流与标准 MIME
     *
     * @param bytes    媒体二进制字节数组
     * @param mimeType 识别后的标准 MIME 类型
     * @date: 2026-12-31 09:56:00
     * @author xiangqian
     */
    public record BinaryMedia(
            /**
             * 媒体二进制字节数组
             */
            byte[] bytes,
            /**
             * 识别后的标准 MIME 类型
             */
            String mimeType
    ) {
    }
}
