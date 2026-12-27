package com.nebula.scribe.media;

import com.nebula.common.core.exception.BizException;
import com.nebula.common.oss.api.ObjectStorageService;
import com.nebula.scribe.vo.ScribeMediaUploadVO;
import org.junit.jupiter.api.Test;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
 * 写作台媒体存储服务单元测试
 * 1. 验证 PNG/JPEG/MP4/WebM 文件魔数识别与非法载荷拒绝
 * 2. 验证 MinIO 对象存储直传（Multipart + Base64）及无 MinIO 时的降级与拦截行为
 *
 * @date: 2026-12-27 17:56:00
 * @author xiangqian
 */
class ScribeMediaStorageServiceTest {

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
     * 构造基于 Mockito 的 MultipartFile 测试替身
     *
     * @param fileName    原始文件名
     * @param contentType 声明 MIME 类型
     * @param content     文件内容字节
     * @return MultipartFile 替身
     * @throws IOException IO 异常
     */
    private static MultipartFile stubMultipart(String fileName, String contentType, byte[] content) throws IOException {
        MultipartFile file = mock(MultipartFile.class);
        when(file.isEmpty()).thenReturn(content == null || content.length == 0);
        when(file.getOriginalFilename()).thenReturn(fileName);
        when(file.getContentType()).thenReturn(contentType);
        when(file.getSize()).thenReturn(content == null ? 0L : (long) content.length);
        when(file.getBytes()).thenReturn(content);
        when(file.getInputStream()).thenAnswer(inv -> new ByteArrayInputStream(content));
        return file;
    }

    /**
     * 验证 MP4 Base64 上传通过魔数识别并成功写入 MinIO 公开桶
     */
    @Test
    void uploadBase64Mp4ToMinioSucceeds() {
        ObjectStorageService oss = mock(ObjectStorageService.class);
        when(oss.upload(eq("public"), any(InputStream.class), anyString(), eq("video/mp4"), eq((long) SAMPLE_MP4.length)))
                .thenReturn("https://s3.orccode.com/public/scribe/1/6/video/20261227/demo.mp4");

        ScribeMediaStorageService service = new ScribeMediaStorageService(
                oss, "public", 20 * 1024 * 1024L, 100 * 1024 * 1024L, 15 * 1024 * 1024L, null);

        String b64 = Base64.getEncoder().encodeToString(SAMPLE_MP4);
        ScribeMediaUploadVO vo = service.uploadBase64(b64, "ep01_s01.mp4", null, "video", 1L, 6L, "video");

        assertEquals("https://s3.orccode.com/public/scribe/1/6/video/20261227/demo.mp4", vo.getUrl());
        assertEquals("video", vo.getMediaKind());
        assertEquals("video/mp4", vo.getContentType());
        assertEquals("minio", vo.getStorage());
        assertNotNull(vo.getObjectKey());
        assertTrue(vo.getObjectKey().startsWith("scribe/1/6/video/"));
        verify(oss).upload(eq("public"), any(InputStream.class), anyString(), eq("video/mp4"), anyLong());
    }

    /**
     * 验证 Multipart PNG 图片上传能提取像素尺寸并落盘 MinIO
     */
    @Test
    void uploadMultipartPngExtractsDimensionsAndUploadsToMinio() throws Exception {
        ObjectStorageService oss = mock(ObjectStorageService.class);
        when(oss.upload(eq("public"), any(InputStream.class), anyString(), eq("image/png"), eq((long) SAMPLE_PNG.length)))
                .thenReturn("https://s3.orccode.com/public/scribe/1/6/storyboard/20261227/frame.png");

        ScribeMediaStorageService service = new ScribeMediaStorageService(
                oss, "public", 20 * 1024 * 1024L, 100 * 1024 * 1024L, 15 * 1024 * 1024L, null);

        MultipartFile file = stubMultipart("s01.png", "image/png", SAMPLE_PNG);
        ScribeMediaUploadVO vo = service.uploadMultipart(file, 1L, 6L, "storyboard");

        assertEquals("image", vo.getMediaKind());
        assertEquals(16, vo.getWidth());
        assertEquals(32, vo.getHeight());
        assertEquals("minio", vo.getStorage());
    }

    /**
     * 验证未启用 MinIO 时小图可降级为 DataURI，视频上传则明确抛出业务异常
     */
    @Test
    void withoutMinioSmallImageFallsBackAndVideoIsRejected() throws Exception {
        ScribeMediaStorageService service = new ScribeMediaStorageService(
                null, "public", 20 * 1024 * 1024L, 100 * 1024 * 1024L, 15 * 1024 * 1024L, null);

        String pngB64 = Base64.getEncoder().encodeToString(SAMPLE_PNG);
        ScribeMediaUploadVO imgVo = service.uploadBase64(pngB64, "a.png", "image/png", "image", 1L, 6L, "storyboard");
        assertEquals("inline_data_uri", imgVo.getStorage());
        assertTrue(imgVo.getUrl().startsWith("data:image/png;base64,"));

        MultipartFile mp4 = stubMultipart("clip.mp4", "video/mp4", SAMPLE_MP4);
        assertThrows(BizException.class, () -> service.uploadMultipart(mp4, 1L, 6L, "video"));
    }

    /**
     * 验证拒绝非图片/视频类型文件与内网 SSRF 地址
     */
    @Test
    void rejectsUnsupportedFileAndInternalSsrfUrl() throws Exception {
        ScribeMediaStorageService service = new ScribeMediaStorageService(
                null, "public", 20 * 1024 * 1024L, 100 * 1024 * 1024L, 15 * 1024 * 1024L, null);

        MultipartFile text = stubMultipart("evil.txt", "text/plain",
                "hello".getBytes(StandardCharsets.UTF_8));
        assertThrows(BizException.class, () -> service.uploadMultipart(text, 1L, 6L, "storyboard"));

        assertThrows(BizException.class,
                () -> service.persistRemoteUrl("http://127.0.0.1:8085/scribe/mcp", "video", 1L, 6L, "video"));
    }
}
