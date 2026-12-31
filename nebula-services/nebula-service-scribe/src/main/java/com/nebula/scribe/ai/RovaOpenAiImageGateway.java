package com.nebula.scribe.ai;

import com.nebula.common.media.image.CustomImageConfig;
import com.nebula.common.media.image.CustomImageConfigResolver;
import com.nebula.common.media.image.ImageGenerationGateway;
import com.nebula.common.media.image.OpenAiCompatibleImageGateway;
import com.nebula.common.media.util.MediaFormatUtils;
import com.nebula.scribe.service.ScribeUserAiConfigService;
import com.nebula.scribe.service.ScribeUserAiConfigService.ResolvedImageConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;

/**
 * 基于 OpenAI 兼容图片协议（Rova 等）的写作台生图网关适配器
 * 1. 底层委托公共 {@link OpenAiCompatibleImageGateway} 执行文生图、参考图图生图与大 PNG 自动压缩
 * 2. 桥接写作台作者级 BYOK 配置 {@link ScribeUserAiConfigService}，保持既有接口与测试 100% 兼容
 *
 * @date: 2026-12-26 19:02:00
 * @author xiangqian
 */
public class RovaOpenAiImageGateway implements ScribeImageGateway {

    /**
     * 底层公共 OpenAI 兼容生图网关
     */
    private final OpenAiCompatibleImageGateway delegate;

    /**
     * 构造默认 OpenAI 兼容生图网关（兼容无 BYOK 服务的单测重载）
     *
     * @param properties 生图配置属性
     */
    public RovaOpenAiImageGateway(ScribeImageProperties properties) {
        this(properties, (ScribeUserAiConfigService) null);
    }

    /**
     * 构造支持作者级 BYOK 动态覆盖的生图网关
     *
     * @param properties          系统默认生图配置属性
     * @param userAiConfigService 作者级动态配置服务（可为 null）
     */
    public RovaOpenAiImageGateway(ScribeImageProperties properties,
                                  ScribeUserAiConfigService userAiConfigService) {
        this.delegate = new OpenAiCompatibleImageGateway(properties, toCustomResolver(userAiConfigService));
    }

    /**
     * 构造带自定义 HTTP 客户端的生图网关（供单测注入）
     *
     * @param properties 生图配置属性
     * @param httpClient HTTP 客户端实例
     */
    public RovaOpenAiImageGateway(ScribeImageProperties properties, CloseableHttpClient httpClient) {
        this(properties, httpClient, null);
    }

    /**
     * 构造完整参数生图网关
     *
     * @param properties          系统默认生图配置属性
     * @param httpClient          HTTP 客户端实例
     * @param userAiConfigService 作者级动态配置服务（可为 null）
     */
    public RovaOpenAiImageGateway(ScribeImageProperties properties,
                                  CloseableHttpClient httpClient,
                                  ScribeUserAiConfigService userAiConfigService) {
        this.delegate = new OpenAiCompatibleImageGateway(properties, httpClient, toCustomResolver(userAiConfigService));
    }

    /**
     * 判断当前作者自定义生图或系统默认生图是否就绪
     *
     * @return 是否可用
     */
    @Override
    public boolean isAvailable() {
        return delegate.isAvailable();
    }

    /**
     * 获取当前生效的生图服务商标识
     *
     * @return 服务商标识
     */
    @Override
    public String provider() {
        return delegate.provider();
    }

    /**
     * 获取当前生效的默认出图尺寸
     *
     * @return 默认尺寸字符串
     */
    @Override
    public String defaultSize() {
        return delegate.defaultSize();
    }

    /**
     * 发起文生图或参考图引导图生图请求
     *
     * @param command 生图指令参数
     * @return 归一化后的生图结果
     */
    @Override
    public GeneratedImage generate(ImageGenerationCommand command) {
        ImageGenerationGateway.GeneratedImage result = delegate.generate(
                new ImageGenerationGateway.ImageGenerationCommand(
                        command.prompt(),
                        command.size(),
                        command.model(),
                        command.referenceImages()
                ));
        return new GeneratedImage(
                result.url(),
                result.mimeType(),
                result.width(),
                result.height(),
                result.size(),
                result.mode(),
                result.model(),
                result.revisedPrompt(),
                result.costMs()
        );
    }

    /**
     * 根据文件魔数识别图片真实 MIME 类型（委托公共工具类）
     *
     * @param bytes    图片字节数组
     * @param fallback 无法识别时的兜底 MIME
     * @return MIME 类型
     */
    static String detectMimeType(byte[] bytes, String fallback) {
        return MediaFormatUtils.detectImageMimeType(bytes, fallback);
    }

    /**
     * 从 PNG 或 JPEG 头部解析像素宽高（委托公共工具类）
     *
     * @param bytes 图片字节数组
     * @return [width, height] 或 null
     */
    static int[] detectDimensions(byte[] bytes) {
        return MediaFormatUtils.detectImageDimensions(bytes);
    }

    /**
     * 将写作台作者配置服务适配为公共生图 BYOK 解析器
     *
     * @param userAiConfigService 作者级动态配置服务
     * @return 公共生图配置解析器或 null
     */
    private static CustomImageConfigResolver toCustomResolver(ScribeUserAiConfigService userAiConfigService) {
        if (userAiConfigService == null) {
            return null;
        }
        return userId -> {
            ResolvedImageConfig custom = userAiConfigService.resolveCustomImage(userId);
            if (custom == null) {
                return null;
            }
            return new CustomImageConfig(
                    custom.provider(),
                    custom.baseUrl(),
                    custom.apiKey(),
                    custom.model(),
                    custom.defaultSize(),
                    custom.timeoutMs()
            );
        };
    }
}
