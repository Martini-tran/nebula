package com.nebula.scribe.ai;

import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.service.ScribeUserAiConfigService;
import com.nebula.scribe.service.ScribeUserAiConfigService.ResolvedImageConfig;
import lombok.extern.slf4j.Slf4j;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.io.entity.ByteArrayEntity;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.util.TimeValue;
import org.apache.hc.core5.util.Timeout;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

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
import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 基于 OpenAI 兼容图片协议（Rova 等）的默认生图网关实现
 * 1. 无参考图时调用 {@code POST /images/generations} 执行文生图；携带参考图时调用 {@code POST /images/edits} 执行图生图保持画风与人物一致
 * 2. 自动兼容 {@code b64_json}、{@code data:image/...} 与远端图片 URL 三种响应形态，统一转为 DataURI 并识别宽高尺寸
 *
 * @date: 2026-12-26 19:02:00
 * @author xiangqian
 */
@Slf4j
public class RovaOpenAiImageGateway implements ScribeImageGateway {

    /**
     * 异常日志中保留的最大上游响应体长度
     */
    private static final int ERROR_BODY_LIMIT = 400;

    /**
     * 单张参考图或下载图片允许的最大字节数（15MB）
     */
    private static final int MAX_IMAGE_BYTES = 15 * 1024 * 1024;

    /**
     * 请求头 User-Agent 标识
     */
    private static final String USER_AGENT = "nebula-scribe-image/1.0";

    /**
     * JSON 序列化与解析器
     */
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * 生图服务配置属性（系统默认）
     */
    private final ScribeImageProperties properties;

    /**
     * 可选作者级动态配置服务（为 null 时仅使用系统默认）
     */
    private final ScribeUserAiConfigService userAiConfigService;

    /**
     * 复用连接池的 HTTP 客户端
     */
    private final CloseableHttpClient httpClient;

    /**
     * 触发自动 JPEG 有损压缩的 PNG 大小阈值（300KB），避免数 MB 无损 PNG 拖慢数据库与页面加载
     */
    private static final int PNG_COMPRESS_THRESHOLD_BYTES = 300 * 1024;

    /**
     * JPEG 压缩画质（0.86 在保留高清细节的同时体积可缩小 12~15 倍）
     */
    private static final float JPEG_QUALITY = 0.86f;

    /**
     * 构造默认 OpenAI 兼容生图网关（兼容无 BYOK 服务的单测重载）
     *
     * @param properties 生图配置属性
     */
    public RovaOpenAiImageGateway(ScribeImageProperties properties) {
        this(properties, (ScribeUserAiConfigService) null);
    }

    /**
     * 构造支持作者级 BYOK 动态覆盖的生图网关（配置短空闲回收、连接活性校验与底层 Socket 超时）
     *
     * @param properties          系统默认生图配置属性
     * @param userAiConfigService 作者级动态配置服务（可为 null）
     */
    public RovaOpenAiImageGateway(ScribeImageProperties properties,
                                  ScribeUserAiConfigService userAiConfigService) {
        this(properties, HttpClients.custom()
                .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                        .setMaxConnTotal(40)
                        .setMaxConnPerRoute(20)
                        .setDefaultConnectionConfig(ConnectionConfig.custom()
                                .setConnectTimeout(Timeout.ofSeconds(15))
                                .setSocketTimeout(Timeout.ofMilliseconds(Math.max(10000, properties.getTimeoutMs())))
                                .setValidateAfterInactivity(TimeValue.ofSeconds(5))
                                .build())
                        .build())
                .evictExpiredConnections()
                .evictIdleConnections(TimeValue.ofSeconds(20))
                .build(), userAiConfigService);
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
        this.properties = properties;
        this.httpClient = httpClient;
        this.userAiConfigService = userAiConfigService;
    }

    /**
     * 判断当前作者自定义生图或系统默认生图是否就绪
     *
     * @return 是否可用
     */
    @Override
    public boolean isAvailable() {
        ScribeImageProperties effective = resolveEffectiveProperties();
        return effective.isEnabled()
                && StringUtils.hasText(effective.getBaseUrl())
                && StringUtils.hasText(effective.getApiKey());
    }

    /**
     * 获取当前生效的生图服务商标识
     *
     * @return 服务商标识
     */
    @Override
    public String provider() {
        ScribeImageProperties effective = resolveEffectiveProperties();
        return StringUtils.hasText(effective.getProvider()) ? effective.getProvider().trim() : "rova";
    }

    /**
     * 获取当前生效的默认出图尺寸
     *
     * @return 默认尺寸字符串
     */
    @Override
    public String defaultSize() {
        ScribeImageProperties effective = resolveEffectiveProperties();
        return StringUtils.hasText(effective.getDefaultSize()) ? effective.getDefaultSize().trim() : "1024x1792";
    }

    /**
     * 发起文生图或参考图引导图生图请求（优先使用当前作者自定义配置，未配则回退系统默认）
     *
     * @param command 生图指令参数
     * @return 归一化后的生图结果
     */
    @Override
    public GeneratedImage generate(ImageGenerationCommand command) {
        ScribeImageProperties effective = resolveEffectiveProperties();
        if (!effective.isEnabled()
                || !StringUtils.hasText(effective.getBaseUrl())
                || !StringUtils.hasText(effective.getApiKey())) {
            throw new BizException(HttpStatus.SERVICE_UNAVAILABLE,
                    "站内 AI 生图尚未启用，请在「模型与存储」页面配置个人生图接口，或在服务端配置默认生图密钥");
        }
        String effProvider = StringUtils.hasText(effective.getProvider()) ? effective.getProvider().trim() : "rova";
        String effDefaultSize = StringUtils.hasText(effective.getDefaultSize()) ? effective.getDefaultSize().trim() : "1024x1792";
        String size = StringUtils.hasText(command.size()) ? command.size().trim() : effDefaultSize;
        String model = StringUtils.hasText(command.model())
                ? command.model().trim()
                : (StringUtils.hasText(effective.getModel()) ? effective.getModel().trim() : null);

        List<BinaryImage> refs = resolveReferenceImages(command.referenceImages());
        boolean useEdit = !refs.isEmpty();
        String mode = useEdit ? "i2i" : "t2i";

        long startMs = System.currentTimeMillis();
        JsonNode root = useEdit
                ? executeEdits(effective, command.prompt(), size, model, refs)
                : executeGenerations(effective, command.prompt(), size, model);

        GeneratedImage image = parseImageResponse(root, size, mode, model, System.currentTimeMillis() - startMs);
        log.info("写作台 AI 生图完成, provider={}, mode={}, size={}, width={}, height={}, refCount={}, costMs={}",
                effProvider, mode, size, image.width(), image.height(), refs.size(), image.costMs());
        return image;
    }

    /**
     * 解析当前请求生效的生图配置（优先作者自定义，未启用时回退系统默认）
     *
     * @return 生效的生图配置属性
     */
    private ScribeImageProperties resolveEffectiveProperties() {
        if (userAiConfigService != null) {
            Long userId = UserContext.getUserId();
            ResolvedImageConfig custom = userId != null ? userAiConfigService.resolveCustomImage(userId) : null;
            if (custom != null) {
                ScribeImageProperties override = new ScribeImageProperties();
                override.setEnabled(true);
                override.setProvider(custom.provider());
                override.setBaseUrl(custom.baseUrl());
                override.setApiKey(custom.apiKey());
                override.setModel(custom.model());
                override.setDefaultSize(custom.defaultSize());
                override.setTimeoutMs(custom.timeoutMs() != null ? custom.timeoutMs() : 240000);
                return override;
            }
        }
        return properties;
    }

    /**
     * 调用 OpenAI 兼容 {@code POST /images/generations} 文生图接口
     *
     * @param cfg    当前生效的生图配置
     * @param prompt 提示词
     * @param size   尺寸
     * @param model  可选模型名
     * @return JSON 响应根节点
     */
    private JsonNode executeGenerations(ScribeImageProperties cfg, String prompt, String size, String model) {
        String endpoint = normalizedBaseUrl(cfg.getBaseUrl()) + "/images/generations";
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("prompt", prompt);
        payload.put("size", size);
        if (StringUtils.hasText(model)) {
            payload.put("model", model);
        }
        String body = JSON.writeValueAsString(payload);

        HttpPost post = new HttpPost(endpoint);
        post.setConfig(buildRequestConfig(cfg.getTimeoutMs()));
        post.setHeader("Authorization", "Bearer " + cfg.getApiKey().trim());
        post.setHeader("User-Agent", USER_AGENT);
        post.setEntity(new StringEntity(body, ContentType.APPLICATION_JSON));
        return executeJsonPost(post, "文生图");
    }

    /**
     * 调用 OpenAI 兼容 {@code POST /images/edits} 参考图编辑接口（multipart/form-data）
     *
     * @param cfg    当前生效的生图配置
     * @param prompt 提示词
     * @param size   尺寸
     * @param model  可选模型名
     * @param refs   已解码的参考图二进制列表
     * @return JSON 响应根节点
     */
    private JsonNode executeEdits(ScribeImageProperties cfg, String prompt, String size, String model, List<BinaryImage> refs) {
        String endpoint = normalizedBaseUrl(cfg.getBaseUrl()) + "/images/edits";
        String boundary = "----NebulaScribeImg" + UUID.randomUUID().toString().replace("-", "");
        byte[] multipartBody = buildMultipartPayload(boundary, prompt, size, model, refs);

        HttpPost post = new HttpPost(endpoint);
        post.setConfig(buildRequestConfig(cfg.getTimeoutMs()));
        post.setHeader("Authorization", "Bearer " + cfg.getApiKey().trim());
        post.setHeader("User-Agent", USER_AGENT);
        post.setEntity(new ByteArrayEntity(
                multipartBody,
                ContentType.create("multipart/form-data", new org.apache.hc.core5.http.message.BasicNameValuePair("boundary", boundary))));
        return executeJsonPost(post, "参考图生图");
    }

    /**
     * 组装 RFC 7578 标准 multipart/form-data 请求体
     *
     * @param boundary 分隔边界字符串
     * @param prompt   提示词
     * @param size     尺寸
     * @param model    可选模型名
     * @param refs     参考图二进制列表
     * @return 完整请求体字节数组
     */
    private byte[] buildMultipartPayload(String boundary,
                                         String prompt,
                                         String size,
                                         String model,
                                         List<BinaryImage> refs) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(65536);
        try {
            writeFormField(out, boundary, "prompt", prompt);
            writeFormField(out, boundary, "size", size);
            if (StringUtils.hasText(model)) {
                writeFormField(out, boundary, "model", model);
            }
            for (int i = 0; i < refs.size(); i++) {
                BinaryImage ref = refs.get(i);
                String ext = extensionOf(ref.mimeType());
                String fileName = "ref_" + (i + 1) + "." + ext;
                out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
                out.write(("Content-Disposition: form-data; name=\"image\"; filename=\"" + fileName + "\"\r\n")
                        .getBytes(StandardCharsets.UTF_8));
                out.write(("Content-Type: " + ref.mimeType() + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                out.write(ref.bytes());
                out.write("\r\n".getBytes(StandardCharsets.UTF_8));
            }
            out.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            return out.toByteArray();
        } catch (IOException e) {
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "构建参考图请求体失败: " + e.getMessage());
        }
    }

    /**
     * 写入单个 multipart 文本字段
     *
     * @param out      输出缓冲
     * @param boundary 分隔边界
     * @param name     字段名
     * @param value    字段值
     * @throws IOException 写入异常
     */
    private static void writeFormField(ByteArrayOutputStream out, String boundary, String name, String value)
            throws IOException {
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(value.getBytes(StandardCharsets.UTF_8));
        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 执行 HTTP POST 并解析 JSON 响应体
     *
     * @param post      已组装的 POST 请求
     * @param sceneName 场景中文名（用于日志与错误提示）
     * @return 解析后的 JSON 根节点
     */
    private JsonNode executeJsonPost(HttpPost post, String sceneName) {
        try {
            return httpClient.execute(post, response -> {
                int code = response.getCode();
                String text = readBodyAsString(response.getEntity());
                if (code < 200 || code >= 300) {
                    log.warn("写作台 AI {} 上游返回异常状态码, status={}, body={}", sceneName, code, brief(text));
                    throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR,
                            "AI 生图调用失败（HTTP " + code + "）：" + extractErrorMessage(text));
                }
                try {
                    return JSON.readTree(text);
                } catch (Exception e) {
                    throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "AI 生图响应 JSON 解析失败");
                }
            });
        } catch (BizException e) {
            throw e;
        } catch (IOException e) {
            log.error("写作台 AI {} 网络通信异常", sceneName, e);
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "AI 生图网络超时或连接中断，请稍后重试");
        }
    }

    /**
     * 解析上游图片响应，统一归一化为 DataURI 并提取像素宽高
     *
     * @param root   响应 JSON 根节点
     * @param size   请求尺寸
     * @param mode   生图模式
     * @param model  请求模型名
     * @param costMs 耗时毫秒数
     * @return 归一化生图结果
     */
    private GeneratedImage parseImageResponse(JsonNode root, String size, String mode, String model, long costMs) {
        JsonNode dataNode = root != null ? root.path("data") : null;
        if (dataNode == null || !dataNode.isArray() || dataNode.isEmpty()) {
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "AI 生图未返回有效图片数据");
        }
        JsonNode first = dataNode.get(0);
        String revisedPrompt = textOrNull(first.get("revised_prompt"));

        BinaryImage binary;
        String b64 = textOrNull(first.get("b64_json"));
        String rawUrl = textOrNull(first.get("url"));
        if (StringUtils.hasText(b64)) {
            byte[] decoded = Base64.getDecoder().decode(b64.replaceAll("\\s+", ""));
            binary = new BinaryImage(decoded, detectMimeType(decoded, "image/png"));
        } else if (StringUtils.hasText(rawUrl)) {
            if (rawUrl.startsWith("data:")) {
                binary = decodeDataUri(rawUrl);
            } else {
                binary = downloadExternalImage(rawUrl);
            }
        } else {
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "AI 生图响应缺少 b64_json 与 url 字段");
        }

        BinaryImage optimized = compressIfLargePng(binary);
        int[] dims = detectDimensions(optimized.bytes());
        String dataUri = "data:" + optimized.mimeType() + ";base64," + Base64.getEncoder().encodeToString(optimized.bytes());
        return new GeneratedImage(
                dataUri,
                optimized.mimeType(),
                dims != null ? dims[0] : null,
                dims != null ? dims[1] : null,
                size,
                mode,
                model,
                revisedPrompt,
                costMs
        );
    }

    /**
     * 将超大无损 PNG（如 2~4MB 的 948x1659 生图产物）无损尺寸转为高清 JPEG，通常可压缩至 150~220KB
     *
     * @param source 原始二进制图片
     * @return 压缩后的图片；体积较小或转码失败时安全回退原图
     */
    private static BinaryImage compressIfLargePng(BinaryImage source) {
        if (source == null || source.bytes() == null
                || !"image/png".equalsIgnoreCase(source.mimeType())
                || source.bytes().length <= PNG_COMPRESS_THRESHOLD_BYTES) {
            return source;
        }
        try {
            BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(source.bytes()));
            if (decoded == null) {
                return source;
            }
            BufferedImage rgb = new BufferedImage(decoded.getWidth(), decoded.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = rgb.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, decoded.getWidth(), decoded.getHeight());
            g.drawImage(decoded, 0, 0, null);
            g.dispose();

            Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
            if (!writers.hasNext()) {
                return source;
            }
            ImageWriter writer = writers.next();
            ByteArrayOutputStream baos = new ByteArrayOutputStream(131072);
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(baos)) {
                writer.setOutput(ios);
                ImageWriteParam param = writer.getDefaultWriteParam();
                if (param.canWriteCompressed()) {
                    param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    param.setCompressionQuality(JPEG_QUALITY);
                }
                writer.write(null, new IIOImage(rgb, null, null), param);
            } finally {
                writer.dispose();
            }
            byte[] jpegBytes = baos.toByteArray();
            if (jpegBytes.length > 0 && jpegBytes.length < source.bytes().length) {
                return new BinaryImage(jpegBytes, "image/jpeg");
            }
            return source;
        } catch (Exception e) {
            log.debug("自动转码 PNG 为高清 JPEG 失败，回退原始 PNG: {}", e.getMessage());
            return source;
        }
    }

    /**
     * 将前端传入的参考图（DataURI 或公网 HTTP(S) URL）统一解析为二进制图片列表
     *
     * @param rawRefs 参考图列表
     * @return 二进制参考图列表
     */
    private List<BinaryImage> resolveReferenceImages(List<String> rawRefs) {
        List<BinaryImage> list = new ArrayList<>();
        if (rawRefs == null || rawRefs.isEmpty()) {
            return list;
        }
        for (String item : rawRefs) {
            if (!StringUtils.hasText(item)) {
                continue;
            }
            String trimmed = item.trim();
            if (trimmed.startsWith("data:image/")) {
                list.add(decodeDataUri(trimmed));
            } else if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                list.add(downloadExternalImage(trimmed));
            }
        }
        return list;
    }

    /**
     * 解码 data:image/...;base64,... 字符串为二进制字节
     *
     * @param dataUri DataURI 字符串
     * @return 二进制图片对象
     */
    private BinaryImage decodeDataUri(String dataUri) {
        int commaIdx = dataUri.indexOf(',');
        if (commaIdx < 0) {
            throw new BizException(HttpStatus.BAD_REQUEST, "参考图 DataURI 格式无效");
        }
        String meta = dataUri.substring(5, commaIdx);
        String mime = meta.contains(";") ? meta.substring(0, meta.indexOf(';')).trim() : "image/png";
        String base64Body = dataUri.substring(commaIdx + 1).replaceAll("\\s+", "");
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64Body);
        } catch (IllegalArgumentException e) {
            throw new BizException(HttpStatus.BAD_REQUEST, "参考图 Base64 内容解码失败");
        }
        if (bytes.length == 0 || bytes.length > MAX_IMAGE_BYTES) {
            throw new BizException(HttpStatus.BAD_REQUEST, "参考图大小无效或超过 15MB 上限");
        }
        return new BinaryImage(bytes, detectMimeType(bytes, StringUtils.hasText(mime) ? mime : "image/png"));
    }

    /**
     * 安全下载公网图片 URL（禁止访问内网/环回地址以防 SSRF，且限制 15MB 上限）
     *
     * @param rawUrl 图片 URL
     * @return 二进制图片对象
     */
    private BinaryImage downloadExternalImage(String rawUrl) {
        URI uri;
        try {
            uri = URI.create(rawUrl);
        } catch (IllegalArgumentException e) {
            throw new BizException(HttpStatus.BAD_REQUEST, "图片 URL 格式无效");
        }
        String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : "";
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "仅支持 http/https 或 DataURI 格式图片");
        }
        assertSafePublicHost(uri.getHost());

        HttpGet get = new HttpGet(uri);
        get.setConfig(buildRequestConfig(Math.min(properties.getTimeoutMs(), 60000)));
        get.setHeader("User-Agent", USER_AGENT);
        try {
            return httpClient.execute(get, response -> {
                int code = response.getCode();
                if (code < 200 || code >= 300) {
                    throw new BizException(HttpStatus.BAD_REQUEST, "下载参考图或生图结果失败（HTTP " + code + "）");
                }
                HttpEntity entity = response.getEntity();
                if (entity == null) {
                    throw new BizException(HttpStatus.BAD_REQUEST, "下载图片内容为空");
                }
                byte[] bytes = EntityUtils.toByteArray(entity, MAX_IMAGE_BYTES);
                if (bytes == null || bytes.length == 0) {
                    throw new BizException(HttpStatus.BAD_REQUEST, "下载图片内容为空");
                }
                String headerMime = entity.getContentType();
                String cleanHeaderMime = headerMime != null && headerMime.contains(";")
                        ? headerMime.substring(0, headerMime.indexOf(';')).trim()
                        : headerMime;
                String fallback = (cleanHeaderMime != null && cleanHeaderMime.startsWith("image/"))
                        ? cleanHeaderMime
                        : "image/png";
                return new BinaryImage(bytes, detectMimeType(bytes, fallback));
            });
        } catch (BizException e) {
            throw e;
        } catch (IOException e) {
            throw new BizException(HttpStatus.BAD_REQUEST, "下载图片失败: " + e.getMessage());
        }
    }

    /**
     * 校验目标主机非本机、环回或内网私网地址，防止 SSRF 探测内部服务
     *
     * @param host 目标主机名
     */
    private static void assertSafePublicHost(String host) {
        if (!StringUtils.hasText(host)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "图片 URL 缺少主机地址");
        }
        String lower = host.toLowerCase(Locale.ROOT);
        if ("localhost".equals(lower) || lower.endsWith(".local") || lower.endsWith(".internal")) {
            throw new BizException(HttpStatus.BAD_REQUEST, "不允许访问本地或内网图片地址");
        }
        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            for (InetAddress addr : addresses) {
                if (addr.isAnyLocalAddress()
                        || addr.isLoopbackAddress()
                        || addr.isLinkLocalAddress()
                        || addr.isSiteLocalAddress()
                        || addr.isMulticastAddress()) {
                    throw new BizException(HttpStatus.BAD_REQUEST, "不允许访问内网或受限网段图片地址");
                }
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException(HttpStatus.BAD_REQUEST, "无法解析图片主机地址");
        }
    }

    /**
     * 根据文件魔数识别图片真实 MIME 类型
     *
     * @param bytes    图片字节数组
     * @param fallback 无法识别时的兜底 MIME
     * @return MIME 类型
     */
    static String detectMimeType(byte[] bytes, String fallback) {
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47) {
            return "image/png";
        }
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (bytes.length >= 12
                && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "image/webp";
        }
        return fallback;
    }

    /**
     * 从 PNG 或 JPEG 头部解析像素宽高，不依赖 AWT 图形环境
     *
     * @param bytes 图片字节数组
     * @return [width, height] 或 null
     */
    static int[] detectDimensions(byte[] bytes) {
        if (bytes == null || bytes.length < 24) {
            return null;
        }
        // PNG IHDR：宽在 [16..19]，高在 [20..23]（大端）
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47) {
            int w = ((bytes[16] & 0xFF) << 24) | ((bytes[17] & 0xFF) << 16)
                    | ((bytes[18] & 0xFF) << 8) | (bytes[19] & 0xFF);
            int h = ((bytes[20] & 0xFF) << 24) | ((bytes[21] & 0xFF) << 16)
                    | ((bytes[22] & 0xFF) << 8) | (bytes[23] & 0xFF);
            return (w > 0 && h > 0) ? new int[]{w, h} : null;
        }
        // JPEG SOF0/SOF2 扫描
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
     * 规范化端点根地址（去除末尾多余斜杠）
     *
     * @param rawBaseUrl 原始根地址
     * @return 规范化后的根地址
     */
    private static String normalizedBaseUrl(String rawBaseUrl) {
        String url = rawBaseUrl.trim();
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }

    /**
     * 构建 HTTP 超时请求配置
     *
     * @param timeoutMs 超时毫秒数
     * @return RequestConfig 实例
     */
    private static RequestConfig buildRequestConfig(int timeoutMs) {
        int safeTimeout = Math.max(10000, timeoutMs);
        return RequestConfig.custom()
                .setResponseTimeout(Timeout.ofMilliseconds(safeTimeout))
                .setConnectionRequestTimeout(Timeout.ofMilliseconds(safeTimeout))
                .build();
    }

    /**
     * 将 MIME 类型映射为标准文件后缀
     *
     * @param mimeType MIME 类型
     * @return 后缀名（png/jpg/webp）
     */
    private static String extensionOf(String mimeType) {
        if ("image/jpeg".equalsIgnoreCase(mimeType)) {
            return "jpg";
        }
        if ("image/webp".equalsIgnoreCase(mimeType)) {
            return "webp";
        }
        return "png";
    }

    /**
     * 读取 HTTP 响应体为 UTF-8 字符串
     *
     * @param entity 响应实体
     * @return 字符串内容
     * @throws IOException 读取异常
     */
    private static String readBodyAsString(HttpEntity entity) throws IOException {
        if (entity == null) {
            return "";
        }
        try {
            return EntityUtils.toString(entity, StandardCharsets.UTF_8);
        } catch (org.apache.hc.core5.http.ParseException e) {
            throw new IOException("解析响应文本失败: " + e.getMessage(), e);
        }
    }

    /**
     * 提取上游错误响应中的可读错误信息
     *
     * @param body 上游原始错误体
     * @return 截断后的简明错误提示
     */
    private static String extractErrorMessage(String body) {
        if (!StringUtils.hasText(body)) {
            return "上游未返回错误详情";
        }
        try {
            JsonNode node = JSON.readTree(body);
            String msg = textOrNull(node.path("error").get("message"));
            if (StringUtils.hasText(msg)) {
                return brief(msg);
            }
            String topMsg = textOrNull(node.get("message"));
            if (StringUtils.hasText(topMsg)) {
                return brief(topMsg);
            }
        } catch (Exception ignored) {
            // 非 JSON 错误体直接截断展示
        }
        return brief(body);
    }

    /**
     * 安全提取 JSON 文本节点
     *
     * @param node JSON 节点
     * @return 字符串或 null
     */
    private static String textOrNull(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        String text = node.asString();
        return StringUtils.hasText(text) ? text : null;
    }

    /**
     * 截断过长文本避免日志污染
     *
     * @param text 原文
     * @return 截断后文本
     */
    private static String brief(String text) {
        if (text == null) {
            return "";
        }
        return text.length() > ERROR_BODY_LIMIT ? text.substring(0, ERROR_BODY_LIMIT) + "..." : text;
    }

    /**
     * 内部二进制图片载体
     * 1. 绑定图片字节与识别后的真实 MIME 类型
     *
     * @param bytes    图片二进制字节
     * @param mimeType 图片 MIME 类型
     * @date: 2026-12-26 19:02:00
     * @author xiangqian
     */
    private record BinaryImage(
            /**
             * 图片二进制字节
             */
            byte[] bytes,
            /**
             * 图片 MIME 类型
             */
            String mimeType
    ) {
    }
}
