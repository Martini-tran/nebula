package com.nebula.common.media;

import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.common.media.image.AspectRatioSizeMapper;
import com.nebula.common.media.image.CustomImageConfig;
import com.nebula.common.media.image.ImageGenerationGateway;
import com.nebula.common.media.image.MediaImageProperties;
import com.nebula.common.media.image.OpenAiCompatibleImageGateway;
import com.nebula.common.media.preview.MediaThumbnailService;
import com.nebula.common.media.sign.HmacMediaSigner;
import com.nebula.common.media.util.MediaFormatUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 公共媒体 SDK 生图网关、缩略图压缩、画幅映射与签名器单元测试
 * 1. 验证画幅映射、负向提示词拼装及 OpenAI 生图网关系统默认与用户 BYOK 覆盖行为
 * 2. 验证多模态 JPEG 缩略图等比压缩与站内直链还原钩子
 * 3. 验证 HMAC-SHA256 恒定时间验签与防篡改校验
 *
 * @date: 2026-12-31 09:56:00
 * @author xiangqian
 */
class MediaSdkCoreComponentsTest {

    /**
     * 清理测试线程中的用户上下文，避免污染其它用例
     */
    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    /**
     * 验证画幅比例映射、显式尺寸校验与负向提示词拼装
     */
    @Test
    void aspectRatioMappingAndPromptMergeWork() {
        assertEquals("1792x1024", AspectRatioSizeMapper.resolveSize(null, "16:9", "1024x1792"));
        assertEquals("1024x1024", AspectRatioSizeMapper.resolveSize("1024x1024", "9:16", "1024x1792"));
        assertEquals("1024x1792", AspectRatioSizeMapper.resolveSize(null, "unknown", "1024x1792"));
        assertThrows(BizException.class, () -> AspectRatioSizeMapper.resolveSize("bad-size", null, "1024x1792"));

        assertEquals("核心卖点特写", AspectRatioSizeMapper.mergePrompt(" 核心卖点特写 ", null));
        assertEquals("核心卖点特写\n严格避免出现：水印, 畸变",
                AspectRatioSizeMapper.mergePrompt("核心卖点特写", "水印, 畸变"));
    }

    /**
     * 验证生图网关在系统默认与用户级 BYOK 动态覆盖下的就绪状态切换
     */
    @Test
    void imageGatewaySupportsSystemDefaultAndByokOverride() {
        MediaImageProperties props = new MediaImageProperties();
        props.setEnabled(false);
        props.setApiKey("");

        ImageGenerationGateway gateway = new OpenAiCompatibleImageGateway(props, userId -> {
            if (Long.valueOf(42L).equals(userId)) {
                return new CustomImageConfig("custom-rova", "https://api.example.com/v1", "sk-user-key", "img-v2", "1024x1024", 60000);
            }
            return null;
        });

        assertFalse(gateway.isAvailable());

        UserContext.set(42L);
        assertTrue(gateway.isAvailable());
        assertEquals("custom-rova", gateway.provider());
        assertEquals("1024x1024", gateway.defaultSize());
    }

    /**
     * 验证多模态缩略图等比压缩与站内链接还原钩子
     *
     * @throws Exception 图像编码异常
     */
    @Test
    void thumbnailServiceCompressesLargeImageAndSupportsInternalResolver() throws Exception {
        BufferedImage img = new BufferedImage(1200, 800, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 1200, 800);
        g.dispose();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        String dataUri = "data:image/png;base64," + Base64.getEncoder().encodeToString(baos.toByteArray());

        MediaThumbnailService previewService = new MediaThumbnailService();
        MediaThumbnailService.ThumbnailResult thumb = previewService.toThumbnail(
                "/api/commerce/media/asset/101?sig=abc",
                512,
                raw -> raw.startsWith("/api/commerce/") ? dataUri : raw);

        assertNotNull(thumb);
        assertEquals("image/jpeg", thumb.mimeType());
        assertEquals(512, thumb.width());
        assertEquals(341, thumb.height());
        assertTrue(thumb.sizeBytes() > 0);
        assertNotNull(MediaFormatUtils.detectImageDimensions(Base64.getDecoder().decode(thumb.base64Data())));
    }

    /**
     * 验证 HMAC-SHA256 媒体签名器加签、验签与防篡改能力
     */
    @Test
    void hmacMediaSignerSignsAndVerifiesReliably() {
        HmacMediaSigner signer = new HmacMediaSigner("unit-test-secret-key");
        String sig = signer.sign("commerce:product:77");
        assertEquals(24, sig.length());
        assertTrue(signer.verify("commerce:product:77", sig));
        assertTrue(signer.verify("commerce:product:77", sig.toUpperCase()));
        assertFalse(signer.verify("commerce:product:78", sig));
        assertFalse(signer.verify("commerce:product:77", "000000000000000000000000"));
    }
}
