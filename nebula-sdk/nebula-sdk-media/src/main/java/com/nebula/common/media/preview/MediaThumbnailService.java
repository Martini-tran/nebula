package com.nebula.common.media.preview;

import com.nebula.common.media.util.MediaFormatUtils;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.util.TimeValue;
import org.apache.hc.core5.util.Timeout;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.StringUtils;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.util.Base64;
import java.util.Iterator;
import java.util.function.UnaryOperator;

/**
 * 公共多模态审图缩略图压缩服务
 * 1. 将 DataURI、站内解析后的图片或公网 HTTP(S) 图片按长边等比压缩为低体积 JPEG 缩略图（默认长边 512px、画质 0.78）
 * 2. 供短剧与电商的 AI Agent / MCP 工具进行视觉质检与亲眼审图，兼顾清晰度与上下文 Token 预算
 *
 * @date: 2026-12-31 09:56:00
 * @author xiangqian
 */
public class MediaThumbnailService {

    /**
     * 日志记录器
     */
    private static final Logger log = LoggerFactory.getLogger(MediaThumbnailService.class);

    /**
     * 默认缩略图最大边长（像素）
     */
    public static final int DEFAULT_MAX_EDGE = 512;

    /**
     * 允许配置的最小缩略图边长（像素）
     */
    private static final int MIN_EDGE = 256;

    /**
     * 允许配置的最大缩略图边长（像素）
     */
    private static final int MAX_EDGE = 768;

    /**
     * 缩略图 JPEG 压缩质量
     */
    private static final float THUMB_JPEG_QUALITY = 0.78f;

    /**
     * 单张原图最大读取字节数（15MB）
     */
    private static final int MAX_SOURCE_BYTES = 15 * 1024 * 1024;

    /**
     * 远端图片拉取 HTTP 客户端
     */
    private final CloseableHttpClient httpClient;

    /**
     * 构造默认多模态缩略图服务
     */
    public MediaThumbnailService() {
        this(HttpClients.custom()
                .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                        .setMaxConnTotal(20)
                        .setMaxConnPerRoute(10)
                        .setDefaultConnectionConfig(ConnectionConfig.custom()
                                .setConnectTimeout(Timeout.ofSeconds(8))
                                .setSocketTimeout(Timeout.ofSeconds(15))
                                .setValidateAfterInactivity(TimeValue.ofSeconds(5))
                                .build())
                        .build())
                .evictExpiredConnections()
                .evictIdleConnections(TimeValue.ofSeconds(20))
                .build());
    }

    /**
     * 构造带自定义 HTTP 客户端的缩略图服务（供测试注入）
     *
     * @param httpClient HTTP 客户端实例
     */
    public MediaThumbnailService(CloseableHttpClient httpClient) {
        this.httpClient = httpClient;
    }

    /**
     * 将任意受支持的图片地址转为低体积 JPEG 缩略图（失败时返回 null 不中断主流程）
     *
     * @param rawUrl  原始图片地址（DataURI 或公网 HTTP(S) URL）
     * @param maxEdge 可选最大边长（像素，自动限制在 256~768，空则默认 512）
     * @return 压缩结果或 null
     */
    public ThumbnailResult toThumbnail(String rawUrl, Integer maxEdge) {
        return toThumbnail(rawUrl, maxEdge, null);
    }

    /**
     * 将图片地址经可选站内还原器转换后压缩为低体积 JPEG 缩略图
     *
     * @param rawUrl              原始图片地址
     * @param maxEdge             可选最大边长（像素，自动限制在 256~768，空则默认 512）
     * @param internalUrlResolver 可选站内签名直链还原函数（如查库还原为 DataURI，省去回环 HTTP 请求）
     * @return 压缩结果或 null
     */
    public ThumbnailResult toThumbnail(String rawUrl, Integer maxEdge, UnaryOperator<String> internalUrlResolver) {
        if (!StringUtils.hasText(rawUrl)) {
            return null;
        }
        int targetEdge = clampEdge(maxEdge);
        try {
            String trimmed = rawUrl.trim();
            String resolved = internalUrlResolver != null ? internalUrlResolver.apply(trimmed) : trimmed;
            if (!StringUtils.hasText(resolved)) {
                return null;
            }
            byte[] sourceBytes = loadImageBytes(resolved.trim());
            if (sourceBytes == null || sourceBytes.length == 0 || sourceBytes.length > MAX_SOURCE_BYTES) {
                return null;
            }
            return compressToJpegThumbnail(sourceBytes, targetEdge);
        } catch (Exception e) {
            log.warn("多模态审图缩略图生成失败，已跳过该图, reason={}", e.getMessage());
            return null;
        }
    }

    /**
     * 压缩原始图像字节为等比 JPEG 缩略图
     *
     * @param sourceBytes 原图字节
     * @param maxEdge     最长边像素上限
     * @return 缩略图结果，无法解码返回 null
     * @throws IOException 编码失败时抛出
     */
    public ThumbnailResult compressToJpegThumbnail(byte[] sourceBytes, int maxEdge) throws IOException {
        BufferedImage src = ImageIO.read(new ByteArrayInputStream(sourceBytes));
        if (src == null || src.getWidth() <= 0 || src.getHeight() <= 0) {
            return null;
        }
        int srcW = src.getWidth();
        int srcH = src.getHeight();
        double scale = Math.min(1.0d, (double) maxEdge / Math.max(srcW, srcH));
        int dstW = Math.max(1, (int) Math.round(srcW * scale));
        int dstH = Math.max(1, (int) Math.round(srcH * scale));

        BufferedImage rgb = new BufferedImage(dstW, dstH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, dstW, dstH);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(src, 0, 0, dstW, dstH, null);
        } finally {
            g.dispose();
        }

        ByteArrayOutputStream baos = new ByteArrayOutputStream(32 * 1024);
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            ImageIO.write(rgb, "jpeg", baos);
        } else {
            ImageWriter writer = writers.next();
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(baos)) {
                writer.setOutput(ios);
                ImageWriteParam param = writer.getDefaultWriteParam();
                if (param.canWriteCompressed()) {
                    param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    param.setCompressionQuality(THUMB_JPEG_QUALITY);
                }
                writer.write(null, new IIOImage(rgb, null, null), param);
            } finally {
                writer.dispose();
            }
        }

        byte[] jpegBytes = baos.toByteArray();
        return new ThumbnailResult(
                "image/jpeg",
                Base64.getEncoder().encodeToString(jpegBytes),
                dstW,
                dstH,
                jpegBytes.length
        );
    }

    /**
     * 加载 DataURI 或公网 HTTP(S) 图片字节
     *
     * @param url 已解析地址
     * @return 图片字节数组
     * @throws IOException 下载或解码异常
     */
    private byte[] loadImageBytes(String url) throws IOException {
        if (url.startsWith("data:image/")) {
            int comma = url.indexOf(',');
            if (comma < 0) {
                return null;
            }
            String meta = url.substring(0, comma);
            String payload = url.substring(comma + 1);
            if (!meta.contains(";base64")) {
                return null;
            }
            return Base64.getDecoder().decode(payload.replaceAll("\\s+", ""));
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return null;
        }
        URI uri = MediaFormatUtils.validatePublicHttpUrl(url);
        HttpGet get = new HttpGet(uri);
        get.setConfig(RequestConfig.custom()
                .setResponseTimeout(Timeout.ofSeconds(15))
                .setConnectionRequestTimeout(Timeout.ofSeconds(5))
                .build());
        return httpClient.execute(get, resp -> {
            int code = resp.getCode();
            if (code < 200 || code >= 300 || resp.getEntity() == null) {
                EntityUtils.consumeQuietly(resp.getEntity());
                return null;
            }
            return EntityUtils.toByteArray(resp.getEntity(), MAX_SOURCE_BYTES);
        });
    }

    /**
     * 规范化缩略图边长
     *
     * @param maxEdge 传入值
     * @return 合法边长（256 ~ 768）
     */
    private static int clampEdge(Integer maxEdge) {
        if (maxEdge == null) {
            return DEFAULT_MAX_EDGE;
        }
        return Math.max(MIN_EDGE, Math.min(MAX_EDGE, maxEdge));
    }

    /**
     * 压缩完成的缩略图元数据与 Base64 正文
     * 1. 承载 JPEG 缩略图的 Base64 正文、宽高与体积信息，便于直接封装为多模态图像消息
     *
     * @param mimeType   MIME 类型（image/jpeg）
     * @param base64Data 纯 Base64 图像数据
     * @param width      缩略图宽度（像素）
     * @param height     缩略图高度（像素）
     * @param sizeBytes  压缩后字节数
     * @date: 2026-12-31 09:56:00
     * @author xiangqian
     */
    public record ThumbnailResult(
            /**
             * MIME 类型
             */
            String mimeType,
            /**
             * 纯 Base64 图像数据
             */
            String base64Data,
            /**
             * 缩略图宽度（像素）
             */
            int width,
            /**
             * 缩略图高度（像素）
             */
            int height,
            /**
             * 压缩后字节数
             */
            int sizeBytes
    ) {
    }
}
