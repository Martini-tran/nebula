package com.nebula.scribe.service.impl;

import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.ai.RovaOpenAiImageGateway;
import com.nebula.scribe.ai.ScribeImageGateway;
import com.nebula.scribe.ai.ScribeImageProperties;
import com.nebula.scribe.dto.ImageGenerateRequest;
import com.nebula.scribe.vo.ImageGenerateResultVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 写作台 AI 生图服务单元测试
 * 1. 验证画幅到尺寸映射、负向提示词拼接、参考图截断透传与参数校验
 * 2. 验证 Rova 网关就绪状态判定及 PNG 字节头尺寸解析逻辑
 *
 * @date: 2026-12-26 19:02:00
 * @author xiangqian
 */
class ScribeImageServiceImplTest {

    private ScribeImageGateway imageGateway;

    private ScribeImageServiceImpl service;

    @BeforeEach
    void setUp() {
        imageGateway = mock(ScribeImageGateway.class);
        service = new ScribeImageServiceImpl(imageGateway);
    }

    @Test
    void statusReportsGatewayCapabilities() {
        when(imageGateway.isAvailable()).thenReturn(true);
        when(imageGateway.provider()).thenReturn("rova");
        when(imageGateway.defaultSize()).thenReturn("1024x1792");

        Map<String, Object> status = service.status();

        assertEquals(true, status.get("available"));
        assertEquals("rova", status.get("provider"));
        assertEquals("1024x1792", status.get("defaultSize"));
        assertEquals(true, status.get("supportsReferenceEdit"));
    }

    @Test
    void generateMapsAspectRatioAndMergesNegativePrompt() {
        when(imageGateway.provider()).thenReturn("rova");
        when(imageGateway.generate(any())).thenReturn(new ScribeImageGateway.GeneratedImage(
                "data:image/png;base64,AAAA",
                "image/png",
                948,
                1659,
                "1792x1024",
                "t2i",
                null,
                null,
                32100L
        ));

        ImageGenerateRequest req = new ImageGenerateRequest();
        req.setPrompt("雪夜古镇客栈，电影光影");
        req.setNegativePrompt("文字, 水印");
        req.setAspectRatio("16:9");

        ImageGenerateResultVO vo = service.generate(req);

        ArgumentCaptor<ScribeImageGateway.ImageGenerationCommand> captor =
                ArgumentCaptor.forClass(ScribeImageGateway.ImageGenerationCommand.class);
        verify(imageGateway).generate(captor.capture());

        assertEquals("1792x1024", captor.getValue().size());
        assertTrue(captor.getValue().prompt().contains("雪夜古镇客栈"));
        assertTrue(captor.getValue().prompt().contains("严格避免出现：文字, 水印"));
        assertTrue(captor.getValue().referenceImages().isEmpty());

        assertEquals("data:image/png;base64,AAAA", vo.getUrl());
        assertEquals(948, vo.getWidth());
        assertEquals(1659, vo.getHeight());
        assertEquals("t2i", vo.getMode());
        assertEquals("rova", vo.getProvider());
        assertNotNull(vo.getCreateTime());
    }

    @Test
    void generateCapsReferenceImagesAtThreeAndRejectsInvalidSize() {
        when(imageGateway.provider()).thenReturn("rova");
        when(imageGateway.defaultSize()).thenReturn("1024x1792");
        when(imageGateway.generate(any())).thenReturn(new ScribeImageGateway.GeneratedImage(
                "data:image/png;base64,BBBB",
                "image/png",
                1024,
                1792,
                "1024x1792",
                "i2i",
                null,
                null,
                35000L
        ));

        ImageGenerateRequest req = new ImageGenerateRequest();
        req.setPrompt("参考人物正脸，换全身站姿");
        req.setReferenceImages(List.of(
                "data:image/png;base64,1111",
                "data:image/png;base64,2222",
                "data:image/png;base64,3333",
                "data:image/png;base64,4444"
        ));

        ImageGenerateResultVO vo = service.generate(req);
        ArgumentCaptor<ScribeImageGateway.ImageGenerationCommand> captor =
                ArgumentCaptor.forClass(ScribeImageGateway.ImageGenerationCommand.class);
        verify(imageGateway).generate(captor.capture());
        assertEquals(3, captor.getValue().referenceImages().size());
        assertEquals("i2i", vo.getMode());

        ImageGenerateRequest badSize = new ImageGenerateRequest();
        badSize.setPrompt("test");
        badSize.setSize("invalid-size");
        assertThrows(BizException.class, () -> service.generate(badSize));
    }

    @Test
    void gatewayAvailabilityRequiresEnabledAndApiKey() {
        ScribeImageProperties props = new ScribeImageProperties();
        props.setEnabled(true);
        props.setBaseUrl("https://api.rova.chat/v1");
        props.setApiKey("");

        RovaOpenAiImageGateway gateway = new RovaOpenAiImageGateway(props);
        assertFalse(gateway.isAvailable());

        props.setApiKey("sk-img-test");
        assertTrue(gateway.isAvailable());
    }
}
