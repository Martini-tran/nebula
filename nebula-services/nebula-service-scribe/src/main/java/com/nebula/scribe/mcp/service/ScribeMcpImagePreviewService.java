package com.nebula.scribe.mcp.service;

import com.nebula.common.media.preview.MediaThumbnailService;
import com.nebula.scribe.entity.ScribeCastingImage;
import com.nebula.scribe.mapper.ScribeCastingImageMapper;
import com.nebula.scribe.media.ScribeMediaSigner;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;

/**
 * MCP 多模态缩略图生成服务（供 Codex / Claude 等多模态客户端「亲眼审图」）
 * 1. 基于公共 {@link MediaThumbnailService} 执行 JPEG 等比缩略图压缩与公网拉取
 * 2. 注入写作台定妆签名直链查库还原器，省去内部回环 HTTP 请求
 *
 * @date: 2026-12-27 23:06:00
 * @author xiangqian
 */
@Service
public class ScribeMcpImagePreviewService {

    /**
     * 默认缩略图最大边长（像素）
     */
    public static final int DEFAULT_MAX_EDGE = MediaThumbnailService.DEFAULT_MAX_EDGE;

    /**
     * 定妆参考图数据访问层（用于将站内签名直链还原为真实图像）
     */
    private final ScribeCastingImageMapper castingImageMapper;

    /**
     * 站内媒体签名校验器
     */
    private final ScribeMediaSigner mediaSigner;

    /**
     * 公共多模态缩略图服务
     */
    private final MediaThumbnailService thumbnailService;

    /**
     * 构造缩略图服务（Spring 自动装配入口）
     *
     * @param castingImageMapper 定妆图 Mapper
     * @param mediaSigner        媒体签名器
     * @param thumbnailService   公共缩略图服务
     */
    @Autowired
    public ScribeMcpImagePreviewService(ScribeCastingImageMapper castingImageMapper,
                                        ScribeMediaSigner mediaSigner,
                                        MediaThumbnailService thumbnailService) {
        this.castingImageMapper = castingImageMapper;
        this.mediaSigner = mediaSigner;
        this.thumbnailService = thumbnailService != null ? thumbnailService : new MediaThumbnailService();
    }

    /**
     * 构造带默认公共缩略图服务的实例
     *
     * @param castingImageMapper 定妆图 Mapper
     * @param mediaSigner        媒体签名器
     */
    public ScribeMcpImagePreviewService(ScribeCastingImageMapper castingImageMapper,
                                        ScribeMediaSigner mediaSigner) {
        this(castingImageMapper, mediaSigner, new MediaThumbnailService());
    }

    /**
     * 构造纯离线缩略图服务（供单元测试直接实例化）
     */
    public ScribeMcpImagePreviewService() {
        this(null, new ScribeMediaSigner(), new MediaThumbnailService());
    }

    /**
     * 将任意受支持的图片地址转为低体积 JPEG 缩略图（失败时返回 null 不中断主流程）
     *
     * @param rawUrl  原始图片地址（DataURI、站内签名直链或公网 HTTP(S) URL）
     * @param maxEdge 可选最大边长（像素，自动限制在 256~768，空则默认 512）
     * @return 压缩结果或 null
     */
    public ThumbnailResult toThumbnail(String rawUrl, Integer maxEdge) {
        MediaThumbnailService.ThumbnailResult result =
                thumbnailService.toThumbnail(rawUrl, maxEdge, this::resolveInternalCastingUrl);
        return toScribeResult(result);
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
        return toScribeResult(thumbnailService.compressToJpegThumbnail(sourceBytes, maxEdge));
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
     * 转换公共缩略图结果为写作台结果载体
     *
     * @param src 公共缩略图结果
     * @return 写作台缩略图结果或 null
     */
    private static ThumbnailResult toScribeResult(MediaThumbnailService.ThumbnailResult src) {
        if (src == null) {
            return null;
        }
        return new ThumbnailResult(
                src.mimeType(),
                src.base64Data(),
                src.width(),
                src.height(),
                src.sizeBytes()
        );
    }

    /**
     * 压缩完成的缩略图元数据与 Base64 正文
     * 1. 承载 JPEG 缩略图的 Base64 正文、宽高与体积信息，供 MCP 工具直接构建多模态图像内容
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
