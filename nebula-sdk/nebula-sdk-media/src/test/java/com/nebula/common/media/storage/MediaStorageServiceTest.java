package com.nebula.common.media.storage;

import com.nebula.common.core.exception.BizException;
import com.nebula.common.media.util.MediaFormatUtils;
import com.nebula.common.oss.api.ObjectStorageService;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 公共媒体存储服务单元测试
 * 1. 验证图片与视频流式上传、Base64 上传、本地合成视频上传及多业务命名空间路径隔离
 * 2. 验证未启用 MinIO 时的降级与视频拦截、非法格式拒绝及内网 SSRF 地址防护
 *
 * @date: 2026-12-31 09:56:00
 * @author xiangqian
 */
class MediaStorageServiceTest {

    /**
     * 最小合法 PNG 头部字节（含 16x32 IHDR）
     */
    private static final byte[] SAMPLE_PNG = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
            0x00, 0x00, 0x00, 0x10, 0x00, 0x00, 0x00, 0x20
    };

    /**
     * 最小合法 MP4 ftyp 魔数头部
     */
    private static final byte[] SAMPLE_MP4 = new byte[]{
            0x00, 0x00, 0x00, 0x18, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm',
            0x00, 0x00, 0x02, 0x00, 'i', 's', 'o', 'm', 'm', 'p', '4', '1'
    };

    /**
     * 验证电商与短剧命名空间上传至 MinIO 时自动生成隔离路径并提取图片宽高
     */
    @Test
    void uploadStreamIsolatesNamespaceAndExtractsImageDimensions() {
        ObjectStorageService oss = mock(ObjectStorageService.class);
        when(oss.upload(eq("public"), any(InputStream.class), anyString(), eq("image/png"), eq((long) SAMPLE_PNG.length)))
                .thenReturn("https://s3.example.com/public/commerce/9/100/product/20261231/a.png");

        MediaStorageService service = new MediaStorageService(oss, null, new MediaStorageProperties(), null);
        MediaUploadResult result = service.uploadStream(
                () -> new ByteArrayInputStream(SAMPLE_PNG),
                SAMPLE_PNG.length,
                "sku_front.png",
                "image/png",
                MediaUploadContext.of("commerce", 9L, 100L, "product"));

        assertEquals("image", result.getMediaKind());
        assertEquals("product", result.getCategory());
        assertEquals(16, result.getWidth());
        assertEquals(32, result.getHeight());
        assertEquals("minio", result.getStorage());
        assertNotNull(result.getObjectKey());
        assertTrue(result.getObjectKey().startsWith("commerce/9/100/product/"));
        verify(oss).upload(eq("public"), any(InputStream.class), anyString(), eq("image/png"), anyLong());
    }

    /**
     * 验证 Base64 MP4 上传与本地合成视频文件上传
     *
     * @throws Exception 文件 IO 异常
     */
    @Test
    void uploadBase64AndLocalVideoToMinioSucceed() throws Exception {
        ObjectStorageService oss = mock(ObjectStorageService.class);
        when(oss.upload(eq("public"), any(InputStream.class), anyString(), eq("video/mp4"), eq((long) SAMPLE_MP4.length)))
                .thenReturn("https://s3.example.com/public/scribe/1/6/video/20261231/clip.mp4");

        MediaStorageService service = new MediaStorageService(oss, null, new MediaStorageProperties(), null);
        String b64 = Base64.getEncoder().encodeToString(SAMPLE_MP4);
        MediaUploadResult b64Res = service.uploadBase64(
                b64, "shot01.mp4", null, MediaUploadContext.of("scribe", 1L, 6L, "video", "video"));
        assertEquals("video", b64Res.getMediaKind());
        assertEquals("video/mp4", b64Res.getContentType());
        assertTrue(b64Res.getObjectKey().startsWith("scribe/1/6/video/"));

        Path tempMp4 = Files.createTempFile("nebula-media-test-", ".mp4");
        try {
            Files.write(tempMp4, SAMPLE_MP4);
            MediaUploadResult fileRes = service.uploadLocalVideoFile(
                    tempMp4, "final_ep01.mp4", MediaUploadContext.of("commerce", 2L, 88L, "video"));
            assertEquals("video", fileRes.getMediaKind());
            assertTrue(fileRes.getObjectKey().startsWith("commerce/2/88/video/"));
        } finally {
            Files.deleteIfExists(tempMp4);
        }
    }

    /**
     * 验证无对象存储时小图降级为内联 DataURI，视频上传则拒绝并提示
     */
    @Test
    void withoutOssSmallImageFallsBackAndVideoIsRejected() {
        MediaStorageService service = new MediaStorageService(null, null, new MediaStorageProperties(), null);
        assertFalse(service.isObjectStorageEnabled(1L));

        String pngB64 = Base64.getEncoder().encodeToString(SAMPLE_PNG);
        MediaUploadResult imgRes = service.uploadBase64(
                pngB64, "thumb.png", "image/png", MediaUploadContext.of("commerce", 1L, 10L, "product", "image"));
        assertEquals("inline_data_uri", imgRes.getStorage());
        assertTrue(imgRes.getUrl().startsWith("data:image/png;base64,"));

        assertThrows(BizException.class, () -> service.uploadStream(
                () -> new ByteArrayInputStream(SAMPLE_MP4),
                SAMPLE_MP4.length,
                "clip.mp4",
                "video/mp4",
                MediaUploadContext.of("commerce", 1L, 10L, "video")));
    }

    /**
     * 验证非法文件类型、媒体类型不匹配与 SSRF 内网地址拦截
     */
    @Test
    void rejectsUnsupportedFileMismatchKindAndInternalSsrfUrls() {
        MediaStorageService service = new MediaStorageService(null, null, new MediaStorageProperties(), null);

        byte[] plainText = "hello world".getBytes(StandardCharsets.UTF_8);
        assertThrows(BizException.class, () -> service.uploadBytes(
                plainText, "evil.txt", "text/plain", MediaUploadContext.of("commerce", 1L, 1L, "product")));

        assertThrows(BizException.class, () -> service.uploadBytes(
                SAMPLE_PNG, "a.png", "image/png", MediaUploadContext.of("commerce", 1L, 1L, "video", "video")));

        assertThrows(BizException.class, () -> service.persistRemoteUrl(
                "http://127.0.0.1:8086/commerce/projects", MediaUploadContext.of("commerce", 1L, 1L, "video")));

        assertThrows(BizException.class, () -> service.persistRemoteUrl(
                "http://localhost/internal", MediaUploadContext.of("commerce", 1L, 1L, "video")));

        String qiniuToken = MediaFormatUtils.buildQiniuUploadToken("ak-test", "sk-test", "nebula-bucket", "commerce/a.jpg");
        assertTrue(qiniuToken.startsWith("ak-test:"));
        assertEquals(3, qiniuToken.split(":").length);
    }
}
