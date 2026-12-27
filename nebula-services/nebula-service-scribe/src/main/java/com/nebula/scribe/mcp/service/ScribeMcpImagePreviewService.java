package com.nebula.scribe.mcp.service;

import com.nebula.scribe.entity.ScribeCastingImage;
import com.nebula.scribe.mapper.ScribeCastingImageMapper;
import com.nebula.scribe.media.ScribeMediaSigner;
import lombok.extern.slf4j.Slf4j;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.util.TimeValue;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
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
import java.net.InetAddress;
import java.net.URI;
import java.util.Base64;
import java.util.Iterator;

/**
 * MCP 多模态缩略图生成服务（供 Codex / Claude 等多模态客户端「亲眼审图」）
 * 1. 支持将 DataURI、站内定妆签名直链或公网 HTTP(S) 图片按长边等比压缩为低体积 JPEG 缩略图
 * 2. 默认长边 512px、画质 0.78，单张体积约 15~45KB，既能看清人物五官/手指/构图，又避免撑爆模型上下文
 *
 * @date: 2026-12-27 23:06:00
 * @author xiangqian
 */
@Slf4j
@Service
public class ScribeMcpImagePreviewService {

    /**
     * 默认缩略图最大边长（像素）
     */
    public static final int DEFAULT_MAX_EDGE = 512;

    /**
     * 允许配置的最小/最大缩略图边长
     */
    private static final int MIN_EDGE = 256;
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
     * 定妆参考图数据访问层（用于将站内签名直链还原为真实图像）
     */
    private final ScribeCastingImageMapper castingImageMapper;

    /**
     * 站内媒体签名校验器
     */
    private final ScribeMediaSigner mediaSigner;

    /**
     * 远端图片拉取 HTTP 客户端
     */
    private final CloseableHttpClient httpClient;

    /**
     * 构造缩略图服务（Spring 自动装配入口）
     *
     * @param castingImageMapper 定妆图 Mapper
     * @param mediaSigner        媒体签名器
     */
    @Autowired
    public ScribeMcpImagePreviewService(ScribeCastingImageMapper castingImageMapper,
                                        ScribeMediaSigner mediaSigner) {
        this.castingImageMapper = castingImageMapper;
        this.mediaSigner = mediaSigner;
        this.httpClient = HttpClients.custom()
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
                .build();
    }

    /**
     * 构造纯离线缩略图服务（供单元测试直接实例化）
     */
    public ScribeMcpImagePreviewService() {
        this(null, new ScribeMediaSigner());
    }

    /**
     * 将任意受支持的图片地址转为低体积 JPEG 缩略图（失败时返回 null 不中断主流程）
     *
     * @param rawUrl  原始图片地址（DataURI、站内签名直链或公网 HTTP(S) URL）
     * @param maxEdge 可选最大边长（像素，自动限制在 256~768，空则默认 512）
     * @return 压缩结果或 null
     */
    public ThumbnailResult toThumbnail(String rawUrl, Integer maxEdge) {
        if (!StringUtils.hasText(rawUrl)) {
            return null;
        }
        int targetEdge = clampEdge(maxEdge);
        try {
            String resolved = resolveInternalCastingUrl(rawUrl.trim());
            byte[] sourceBytes = loadImageBytes(resolved);
            if (sourceBytes == null || sourceBytes.length == 0 || sourceBytes.length > MAX_SOURCE_BYTES) {
                return null;
            }
            return compressToJpegThumbnail(sourceBytes, targetEdge);
        } catch (Exception e) {
            log.warn("MCP 审图缩略图生成失败，已跳过该图, reason={}", e.getMessage());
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
     * 若传入的是站内定妆签名直链，则从数据库直接还原原图内容（省去回环 HTTP 请求）
     *
     * @param url 原始 URL
     * @return 解析后的 DataURI 或原 URL
     */
    private String resolveInternalCastingUrl(String url) {
        if (castingImageMapper == null || mediaSigner == null) {
            return url;
        }
        Long imageId = mediaSigner.extractVerifiedCastingImageId(url);
        if (imageId == null) {
            return url;
        }
        ScribeCastingImage entity = castingImageMapper.selectById(imageId);
        return (entity != null && StringUtils.hasText(entity.getUrl())) ? entity.getUrl().trim() : url;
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
        URI uri = URI.create(url);
        validatePublicRemoteHost(uri);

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
     * 基础 SSRF 防护：禁止抓取回环、链路本地与多播地址
     *
     * @param uri 目标 URI
     * @throws IOException 非法主机时抛出
     */
    private void validatePublicRemoteHost(URI uri) throws IOException {
        String host = uri.getHost();
        if (!StringUtils.hasText(host)) {
            throw new IOException("图片链接缺少主机名");
        }
        InetAddress addr = InetAddress.getByName(host);
        if (addr.isAnyLocalAddress() || addr.isLoopbackAddress() || addr.isLinkLocalAddress() || addr.isMulticastAddress()) {
            throw new IOException("禁止抓取受限内网地址");
        }
    }

    /**
     * 规范化缩略图边长
     *
     * @param maxEdge 传入值
     * @return 合法边长
     */
    private static int clampEdge(Integer maxEdge) {
        if (maxEdge == null) {
            return DEFAULT_MAX_EDGE;
        }
        return Math.max(MIN_EDGE, Math.min(MAX_EDGE, maxEdge));
    }

    /**
     * 压缩完成的缩略图元数据与 Base64 正文
     *
     * @param mimeType   MIME 类型（image/jpeg）
     * @param base64Data 纯 Base64 图像数据
     * @param width      缩略图宽度（像素）
     * @param height     缩略图高度（像素）
     * @param sizeBytes  压缩后字节数
     * @date: 2026-12-27 23:06:00
     * @author xiangqian
     */
    public record ThumbnailResult(
            /**
             * MIME 类型
             */
            String mimeType,
            /**
             * Base64 图像数据
             */
            String base64Data,
            /**
             * 缩略图宽度
             */
            int width,
            /**
             * 缩略图高度
             */
            int height,
            /**
             * 字节大小
             */
            int sizeBytes
    ) {
    }
}
