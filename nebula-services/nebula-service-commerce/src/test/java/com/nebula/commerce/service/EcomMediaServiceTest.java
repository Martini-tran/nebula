package com.nebula.commerce.service;

import com.nebula.commerce.dto.EcomImageGenerateRequest;
import com.nebula.commerce.entity.EcomProject;
import com.nebula.commerce.entity.EcomShotTake;
import com.nebula.commerce.mapper.EcomProjectMapper;
import com.nebula.commerce.vo.EcomImageGenerateResultVO;
import com.nebula.common.media.image.ImageGenerationGateway;
import com.nebula.common.media.preview.MediaThumbnailService;
import com.nebula.common.media.storage.MediaStorageProperties;
import com.nebula.common.media.storage.MediaStorageService;
import com.nebula.common.media.storage.MediaUploadResult;
import com.nebula.common.oss.api.ObjectStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 电商媒体服务（基于 nebula-sdk-media）单元测试
 * 1. 验证电商商品实拍图与分镜视频一键上传并写入 Take 池
 * 2. 验证商品参考图引导图生图后自动归档至 MinIO 及多模态审图缩略图压缩
 *
 * @date: 2026-12-31 10:08:00
 * @author xiangqian
 */
class EcomMediaServiceTest {

    /**
     * 最小合法 PNG 头部字节（16x32）
     */
    private static final byte[] SAMPLE_PNG = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
            0x00, 0x00, 0x00, 0x10, 0x00, 0x00, 0x00, 0x20
    };

    /**
     * 模拟对象存储服务
     */
    private ObjectStorageService oss;

    /**
     * 模拟 AI 生图网关
     */
    private ImageGenerationGateway imageGateway;

    /**
     * 模拟带货项目 Mapper
     */
    private EcomProjectMapper projectMapper;

    /**
     * 模拟分镜 Take 服务
     */
    private EcomStoryboardService storyboardService;

    /**
     * 待测电商媒体服务
     */
    private EcomMediaService service;

    /**
     * 初始化测试依赖并组装真实公共媒体引擎实例
     */
    @BeforeEach
    void setUp() {
        oss = mock(ObjectStorageService.class);
        imageGateway = mock(ImageGenerationGateway.class);
        projectMapper = mock(EcomProjectMapper.class);
        storyboardService = mock(EcomStoryboardService.class);

        MediaStorageProperties props = new MediaStorageProperties();
        props.setDefaultNamespace("commerce");
        MediaStorageService storageService = new MediaStorageService(oss, null, props, null);
        MediaThumbnailService thumbnailService = new MediaThumbnailService();

        service = new EcomMediaService(storageService, imageGateway, thumbnailService, projectMapper, storyboardService);

        EcomProject ownedProject = new EcomProject();
        ownedProject.setId(50L);
        ownedProject.setUserId(7L);
        when(projectMapper.selectOne(any())).thenReturn(ownedProject);
    }

    /**
     * 验证电商一键上传分镜首帧图自动归档 commerce 命名空间并创建选定 Take
     *
     * @throws Exception IO 异常
     */
    @Test
    void uploadShotTakeArchivesToCommerceNamespaceAndCreatesSelectedTake() throws Exception {
        when(oss.upload(eq("public"), any(InputStream.class), anyString(), eq("image/png"), eq((long) SAMPLE_PNG.length)))
                .thenReturn("https://s3.example.com/public/commerce/7/50/storyboard/20261231/shot1.png");
        when(storyboardService.addTake(eq(7L), eq(50L), eq(301L), any(EcomShotTake.class)))
                .thenAnswer(inv -> {
                    EcomShotTake t = inv.getArgument(3);
                    t.setId(901L);
                    return t;
                });

        MultipartFile file = mock(MultipartFile.class);
        when(file.isEmpty()).thenReturn(false);
        when(file.getSize()).thenReturn((long) SAMPLE_PNG.length);
        when(file.getOriginalFilename()).thenReturn("hook_frame.png");
        when(file.getContentType()).thenReturn("image/png");
        when(file.getInputStream()).thenAnswer(inv -> new ByteArrayInputStream(SAMPLE_PNG));

        Map<String, Object> result = service.uploadShotTake(
                7L, 50L, 301L, file, null, "首帧 Take 1", "gemini-img", "ecom.keyframe", "商品特写", true);

        MediaUploadResult media = (MediaUploadResult) result.get("media");
        EcomShotTake take = (EcomShotTake) result.get("take");

        assertNotNull(media);
        assertTrue(media.getObjectKey().startsWith("commerce/7/50/storyboard/"));
        assertEquals(901L, take.getId());
        assertEquals("keyframe", take.getTakeType());
        assertEquals(1, take.getIsSelected());
        assertEquals(media.getUrl(), take.getImageUrl());
    }

    /**
     * 验证电商商品参考图生图自动透传最多 3 张参考图并将结果持久化至 MinIO
     */
    @Test
    void generateImageUsesProductReferencesAndPersistsToMinio() {
        String sampleDataUri = "data:image/png;base64," + Base64.getEncoder().encodeToString(SAMPLE_PNG);
        when(imageGateway.provider()).thenReturn("rova");
        when(imageGateway.defaultSize()).thenReturn("1024x1792");
        when(imageGateway.generate(any())).thenReturn(new ImageGenerationGateway.GeneratedImage(
                sampleDataUri, "image/png", 16, 32, "1024x1792", "i2i", "rova-v1", null, 1200L));
        when(oss.upload(eq("public"), any(InputStream.class), anyString(), eq("image/png"), anyLong()))
                .thenReturn("https://s3.example.com/public/commerce/7/50/storyboard/20261231/gen.png");

        EcomImageGenerateRequest req = new EcomImageGenerateRequest();
        req.setProjectId(50L);
        req.setPrompt("保温杯微距特写，自然窗光");
        req.setNegativePrompt("水印, 畸变");
        req.setAspectRatio("9:16");
        req.setReferenceImages(List.of(sampleDataUri, sampleDataUri, sampleDataUri, sampleDataUri));

        EcomImageGenerateResultVO vo = service.generateImage(7L, req);

        ArgumentCaptor<ImageGenerationGateway.ImageGenerationCommand> captor =
                ArgumentCaptor.forClass(ImageGenerationGateway.ImageGenerationCommand.class);
        verify(imageGateway).generate(captor.capture());
        assertEquals(3, captor.getValue().referenceImages().size());
        assertTrue(captor.getValue().prompt().contains("严格避免出现：水印, 畸变"));

        assertEquals("minio", vo.getStorage());
        assertEquals("i2i", vo.getMode());
        assertTrue(vo.getObjectKey().startsWith("commerce/7/50/storyboard/"));
        assertEquals("https://s3.example.com/public/commerce/7/50/storyboard/20261231/gen.png", vo.getUrl());
    }

    /**
     * 验证电商审图缩略图压缩接口输出等比 JPEG 缩略图
     *
     * @throws Exception 图像编码异常
     */
    @Test
    void createPreviewThumbnailCompressesProductImage() throws Exception {
        BufferedImage img = new BufferedImage(800, 1200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.ORANGE);
        g.fillRect(0, 0, 800, 1200);
        g.dispose();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        String dataUri = "data:image/png;base64," + Base64.getEncoder().encodeToString(baos.toByteArray());

        MediaThumbnailService.ThumbnailResult thumb = service.createPreviewThumbnail(dataUri, 512);
        assertEquals("image/jpeg", thumb.mimeType());
        assertEquals(341, thumb.width());
        assertEquals(512, thumb.height());
    }
}
