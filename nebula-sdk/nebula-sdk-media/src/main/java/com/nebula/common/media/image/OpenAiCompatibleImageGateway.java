package com.nebula.common.media.image;

import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.common.media.util.MediaFormatUtils;
import com.nebula.common.media.util.MediaFormatUtils.BinaryMedia;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 基于 OpenAI 兼容图片协议（Rova 等）的公共 AI 生图网关实现
 * 1. 无参考图时调用 {@code POST /images/generations} 执行文生图；携带参考图时调用 {@code POST /images/edits} 执行图生图锁形/锁脸
 * 2. 自动兼容 {@code b64_json}、{@code data:image/...} 与远端图片 URL 三种响应形态，自动将超大 PNG 压缩为高清 JPEG 并提取宽高
 * 3. 支持按当前登录用户经 {@link CustomImageConfigResolver} 动态覆盖配置（BYOK），未配置时自动回退系统默认参数
 *
 * @date: 2026-12-31 09:56:00
 * @author xiangqian
 */
public class OpenAiCompatibleImageGateway implements ImageGenerationGateway {

    /**
     * 日志记录器
     */
    private static final Logger log = LoggerFactory.getLogger(OpenAiCompatibleImageGateway.class);

    /**
     * 异常日志中保留的最大上游响应体长度
     */
    private static final int ERROR_BODY_LIMIT = 400;

    /**
     * 单张参考图或下载图片允许的最大字节数（15MB）
     */
    private static final int MAX_IMAGE_BYTES = 15 * 1024 * 1024;

    /**
     * 触发自动 JPEG 有损压缩的 PNG 体积阈值（300KB）
     */
    private static final int PNG_COMPRESS_THRESHOLD_BYTES = 300 * 1024;

    /**
     * 自动压缩后的高清 JPEG 画质
     */
    private static final float JPEG_QUALITY = 0.86f;

    /**
     * 请求头 User-Agent 标识
     */
    private static final String USER_AGENT = "nebula-media-image/1.0";

    /**
     * JSON 序列化与解析器
     */
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * 系统默认生图配置属性
     */
    private final MediaImageProperties properties;

    /**
     * 可选用户级动态配置解析器
     */
    private final CustomImageConfigResolver customConfigResolver;

    /**
     * 复用连接池的 HTTP 客户端
     */
    private final CloseableHttpClient httpClient;

    /**
     * 构造使用系统默认配置的生图网关
     *
     * @param properties 系统默认生图配置属性
     */
    public OpenAiCompatibleImageGateway(MediaImageProperties properties) {
        this(properties, (CustomImageConfigResolver) null);
    }

    /**
     * 构造支持 BYOK 动态覆盖的生图网关
     *
     * @param properties           系统默认生图配置属性
     * @param customConfigResolver 用户级动态配置解析器（可为 null）
     */
    public OpenAiCompatibleImageGateway(MediaImageProperties properties,
                                        CustomImageConfigResolver customConfigResolver) {
        this(properties, createDefaultHttpClient(properties != null ? properties.getTimeoutMs() : 240000), customConfigResolver);
    }

    /**
     * 构造带自定义 HTTP 客户端的生图网关（供测试注入）
     *
     * @param properties 系统默认生图配置属性
     * @param httpClient HTTP 客户端实例
     */
    public OpenAiCompatibleImageGateway(MediaImageProperties properties, CloseableHttpClient httpClient) {
        this(properties, httpClient, null);
    }

    /**
     * 构造全量依赖生图网关
     *
     * @param properties           系统默认生图配置属性
     * @param httpClient           HTTP 客户端实例
     * @param customConfigResolver 用户级动态配置解析器（可为 null）
     */
    public OpenAiCompatibleImageGateway(MediaImageProperties properties,
                                        CloseableHttpClient httpClient,
                                        CustomImageConfigResolver customConfigResolver) {
        this.properties = properties != null ? properties : new MediaImageProperties();
        this.httpClient = httpClient;
        this.customConfigResolver = customConfigResolver;
    }

    /**
     * 创建适配高分辨率生图长耗时的默认 HTTP 客户端
     *
     * @param timeoutMs 超时毫秒数
     * @return HTTP 客户端实例
     */
    public static CloseableHttpClient createDefaultHttpClient(int timeoutMs) {
        return HttpClients.custom()
                .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                        .setMaxConnTotal(40)
                        .setMaxConnPerRoute(20)
                        .setDefaultConnectionConfig(ConnectionConfig.custom()
                                .setConnectTimeout(Timeout.ofSeconds(15))
                                .setSocketTimeout(Timeout.ofMilliseconds(Math.max(10000, timeoutMs)))
                                .setValidateAfterInactivity(TimeValue.ofSeconds(5))
                                .build())
                        .build())
                .evictExpiredConnections()
                .evictIdleConnections(TimeValue.ofSeconds(20))
                .build();
    }

    /**
     * 判断当前用户自定义生图或系统默认生图是否已就绪
     *
     * @return true 表示可用
     */
    @Override
    public boolean isAvailable() {
        MediaImageProperties effective = resolveEffectiveProperties();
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
        MediaImageProperties effective = resolveEffectiveProperties();
        return StringUtils.hasText(effective.getProvider()) ? effective.getProvider().trim() : "rova";
    }

    /**
     * 获取当前生效的默认出图尺寸
     *
     * @return 默认尺寸字符串
     */
    @Override
    public String defaultSize() {
        MediaImageProperties effective = resolveEffectiveProperties();
        return StringUtils.hasText(effective.getDefaultSize()) ? effective.getDefaultSize().trim() : "1024x1792";
    }

    /**
     * 发起文生图或参考图引导图生图请求
     *
     * @param command 生图指令参数
     * @return 归一化生图结果
     */
    @Override
    public GeneratedImage generate(ImageGenerationCommand command) {
        MediaImageProperties effective = resolveEffectiveProperties();
        if (!effective.isEnabled()
                || !StringUtils.hasText(effective.getBaseUrl())
                || !StringUtils.hasText(effective.getApiKey())) {
            throw new BizException(HttpStatus.SERVICE_UNAVAILABLE,
                    "站内 AI 生图尚未启用，请配置个人生图接口或在服务端配置默认生图密钥");
        }
        String effProvider = StringUtils.hasText(effective.getProvider()) ? effective.getProvider().trim() : "rova";
        String effDefaultSize = StringUtils.hasText(effective.getDefaultSize()) ? effective.getDefaultSize().trim() : "1024x1792";
        String size = StringUtils.hasText(command.size()) ? command.size().trim() : effDefaultSize;
        String model = StringUtils.hasText(command.model())
                ? command.model().trim()
                : (StringUtils.hasText(effective.getModel()) ? effective.getModel().trim() : null);

        List<BinaryMedia> refs = resolveReferenceImages(command.referenceImages());
        boolean useEdit = !refs.isEmpty();
        String mode = useEdit ? "i2i" : "t2i";

        long startMs = System.currentTimeMillis();
        JsonNode root = useEdit
                ? executeEdits(effective, command.prompt(), size, model, refs)
                : executeGenerations(effective, command.prompt(), size, model);

        GeneratedImage image = parseImageResponse(root, size, mode, model, System.currentTimeMillis() - startMs);
        log.info("AI 生图完成, provider={}, mode={}, size={}, width={}, height={}, refCount={}, costMs={}",
                effProvider, mode, size, image.width(), image.height(), refs.size(), image.costMs());
        return image;
    }

    /**
     * 解析当前请求生效的生图配置（优先用户自定义，未启用时回退系统默认）
     *
     * @return 生效的生图配置属性
     */
    private MediaImageProperties resolveEffectiveProperties() {
        if (customConfigResolver != null) {
            Long userId = UserContext.getUserId();
            CustomImageConfig custom = userId != null ? customConfigResolver.resolve(userId) : null;
            if (custom != null) {
                MediaImageProperties override = new MediaImageProperties();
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
     * @param cfg    生效配置
     * @param prompt 提示词
     * @param size   尺寸
     * @param model  可选模型名
     * @return JSON 响应根节点
     */
    private JsonNode executeGenerations(MediaImageProperties cfg, String prompt, String size, String model) {
        String endpoint = MediaFormatUtils.trimTrailingSlash(cfg.getBaseUrl()) + "/images/generations";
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
     * 调用 OpenAI 兼容 {@code POST /images/edits} 参考图编辑接口
     *
     * @param cfg    生效配置
     * @param prompt 提示词
     * @param size   尺寸
     * @param model  可选模型名
     * @param refs   已解码的参考图二进制列表
     * @return JSON 响应根节点
     */
    private JsonNode executeEdits(MediaImageProperties cfg, String prompt, String size, String model, List<BinaryMedia> refs) {
        String endpoint = MediaFormatUtils.trimTrailingSlash(cfg.getBaseUrl()) + "/images/edits";
        String boundary = "----NebulaMediaImg" + UUID.randomUUID().toString().replace("-", "");
        byte[] multipartBody = buildMultipartPayload(boundary, prompt, size, model, refs);

        HttpPost post = new HttpPost(endpoint);
        post.setConfig(buildRequestConfig(cfg.getTimeoutMs()));
        post.setHeader("Authorization", "Bearer " + cfg.getApiKey().trim());
        post.setHeader("User-Agent", USER_AGENT);
        post.setEntity(new ByteArrayEntity(
                multipartBody,
                ContentType.create("multipart/form-data",
                        new org.apache.hc.core5.http.message.BasicNameValuePair("boundary", boundary))));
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
                                         List<BinaryMedia> refs) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(65536);
        try {
            writeFormField(out, boundary, "prompt", prompt);
            writeFormField(out, boundary, "size", size);
            if (StringUtils.hasText(model)) {
                writeFormField(out, boundary, "model", model);
            }
            for (int i = 0; i < refs.size(); i++) {
                BinaryMedia ref = refs.get(i);
                String ext = MediaFormatUtils.extensionOf(ref.mimeType());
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
     * @param sceneName 场景中文名
     * @return 解析后的 JSON 根节点
     */
    private JsonNode executeJsonPost(HttpPost post, String sceneName) {
        try {
            return httpClient.execute(post, response -> {
                int code = response.getCode();
                String text = readBodyAsString(response.getEntity());
                if (code < 200 || code >= 300) {
                    log.warn("AI {} 上游返回异常状态码, status={}, body={}", sceneName, code, brief(text));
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
            log.error("AI {} 网络通信异常", sceneName, e);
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

        BinaryMedia binary;
        String b64 = textOrNull(first.get("b64_json"));
        String rawUrl = textOrNull(first.get("url"));
        if (StringUtils.hasText(b64)) {
            byte[] decoded = Base64.getDecoder().decode(b64.replaceAll("\\s+", ""));
            binary = new BinaryMedia(decoded, MediaFormatUtils.detectImageMimeType(decoded, "image/png"));
        } else if (StringUtils.hasText(rawUrl)) {
            if (rawUrl.startsWith("data:")) {
                binary = MediaFormatUtils.decodeImageDataUri(rawUrl, MAX_IMAGE_BYTES);
            } else {
                binary = downloadExternalImage(rawUrl);
            }
        } else {
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "AI 生图响应缺少 b64_json 与 url 字段");
        }

        BinaryMedia optimized = MediaFormatUtils.compressLargePngToJpeg(
                binary.bytes(), binary.mimeType(), PNG_COMPRESS_THRESHOLD_BYTES, JPEG_QUALITY);
        int[] dims = MediaFormatUtils.detectImageDimensions(optimized.bytes());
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
     * 将传入的参考图（DataURI 或公网 HTTP(S) URL）统一解析为二进制图片列表
     *
     * @param rawRefs 参考图列表
     * @return 二进制参考图列表
     */
    private List<BinaryMedia> resolveReferenceImages(List<String> rawRefs) {
        List<BinaryMedia> list = new ArrayList<>();
        if (rawRefs == null || rawRefs.isEmpty()) {
            return list;
        }
        for (String item : rawRefs) {
            if (!StringUtils.hasText(item)) {
                continue;
            }
            String trimmed = item.trim();
            if (trimmed.startsWith("data:image/")) {
                list.add(MediaFormatUtils.decodeImageDataUri(trimmed, MAX_IMAGE_BYTES));
            } else if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                list.add(downloadExternalImage(trimmed));
            }
        }
        return list;
    }

    /**
     * 安全下载公网图片 URL（通过 SSRF 校验并限制 15MB 上限）
     *
     * @param rawUrl 图片 URL
     * @return 二进制图片对象
     */
    private BinaryMedia downloadExternalImage(String rawUrl) {
        URI uri = MediaFormatUtils.validatePublicHttpUrl(rawUrl);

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
                return new BinaryMedia(bytes, MediaFormatUtils.detectImageMimeType(bytes, fallback));
            });
        } catch (BizException e) {
            throw e;
        } catch (IOException e) {
            throw new BizException(HttpStatus.BAD_REQUEST, "下载图片失败: " + e.getMessage());
        }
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
}
