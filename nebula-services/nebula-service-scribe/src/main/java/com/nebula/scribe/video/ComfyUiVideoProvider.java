package com.nebula.scribe.video;

import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.exception.BizException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * ComfyUI 标准 API 视频与 Depth 强控提供商实现
 * 1. 支持对接局域网/本机 ComfyUI（如 {@code http://127.0.0.1:8188}）及兼容标准 {@code /upload/image} + {@code /prompt} + {@code /history} 协议的云端 ComfyUI 节点
 * 2. 自动把 MinIO 直链或 DataURI 素材转传至 ComfyUI 输入目录，替换真实文件名后提交执行并解析成品下载链接
 *
 * @date: 2026-12-31 19:58:00
 * @author xiangqian
 */
@Slf4j
@Component
public class ComfyUiVideoProvider implements VideoGenerationProvider {

    /**
     * 提供商编码
     */
    public static final String CODE = "comfyui";

    /**
     * Jackson JSON 读写器
     */
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * 默认 ComfyUI 服务地址（可被作者每次请求参数覆盖）
     */
    private final String defaultBaseUrl;

    /**
     * 默认 ComfyUI 鉴权密钥（可为空）
     */
    private final String defaultApiKey;

    /**
     * HTTP 请求超时时间（毫秒）
     */
    private final int timeoutMs;

    /**
     * Java 标准 HTTP 客户端
     */
    private final HttpClient httpClient;

    /**
     * 构造 ComfyUI 视频提供商（Spring 自动装配入口）
     *
     * @param defaultBaseUrl 默认 ComfyUI 服务根地址
     * @param defaultApiKey  默认鉴权密钥
     * @param timeoutMs      请求超时毫秒数
     */
    @Autowired
    public ComfyUiVideoProvider(
            @Value("${nebula.scribe.video.comfyui.base-url:}") String defaultBaseUrl,
            @Value("${nebula.scribe.video.comfyui.api-key:}") String defaultApiKey,
            @Value("${nebula.scribe.video.comfyui.timeout-ms:60000}") int timeoutMs) {
        this(defaultBaseUrl, defaultApiKey, timeoutMs, HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build());
    }

    /**
     * 构造带自定义 HttpClient 的 ComfyUI 提供商（供单元测试注入）
     *
     * @param defaultBaseUrl 默认 ComfyUI 服务根地址
     * @param defaultApiKey  默认鉴权密钥
     * @param timeoutMs      请求超时毫秒数
     * @param httpClient     自定义 HTTP 客户端
     */
    public ComfyUiVideoProvider(String defaultBaseUrl,
                                String defaultApiKey,
                                int timeoutMs,
                                HttpClient httpClient) {
        this.defaultBaseUrl = defaultBaseUrl == null ? "" : defaultBaseUrl.trim();
        this.defaultApiKey = defaultApiKey == null ? "" : defaultApiKey.trim();
        this.timeoutMs = Math.max(5000, timeoutMs);
        this.httpClient = httpClient;
    }

    /**
     * 返回提供商编码
     *
     * @return {@code comfyui}
     */
    @Override
    public String providerCode() {
        return CODE;
    }

    /**
     * 返回中文展示名称
     *
     * @return 提供商展示名称
     */
    @Override
    public String displayName() {
        return "ComfyUI（本机 / 云端 API）";
    }

    /**
     * 声明 ComfyUI 支持全部高控视频与深度图能力
     *
     * @return 能力集合
     */
    @Override
    public Set<VideoCapability> capabilities() {
        return EnumSet.allOf(VideoCapability.class);
    }

    /**
     * 判断是否具备可用的 ComfyUI 地址
     *
     * @param overrideBaseUrl 可选覆写地址
     * @return true 表示可用
     */
    @Override
    public boolean isAvailable(String overrideBaseUrl) {
        return StringUtils.hasText(resolveBaseUrl(overrideBaseUrl));
    }

    /**
     * 上传输入素材至 ComfyUI 并提交 Workflow JSON 至 {@code /prompt}
     *
     * @param command 标准化视频生成命令
     * @return 提交结果（含 ComfyUI prompt_id 与替换真实文件名后的 Workflow）
     */
    @Override
    public VideoSubmitResult submit(VideoGenerationCommand command) {
        String baseUrl = resolveBaseUrl(command.providerBaseUrl());
        if (!StringUtils.hasText(baseUrl)) {
            throw new BizException(HttpStatus.BAD_REQUEST,
                    "尚未配置 ComfyUI 服务地址，请填写 ComfyUI Base URL，或改用「离线 Workflow 导出」模式");
        }
        String apiKey = resolveApiKey(command.providerApiKey());
        String workflowJson = command.compiledWorkflowJson();

        // 将命令中的远端/DataURI 资产上传至 ComfyUI input 目录并替换工作流内文件名
        workflowJson = uploadAndRewriteAsset(baseUrl, apiKey, workflowJson, command.startFrameUrl(), "start_frame.png");
        workflowJson = uploadAndRewriteAsset(baseUrl, apiKey, workflowJson, command.endFrameUrl(), "end_frame.png");
        workflowJson = uploadAndRewriteAsset(baseUrl, apiKey, workflowJson, command.depthFrame0Url(), "frame0_depth.png");
        workflowJson = uploadAndRewriteAsset(baseUrl, apiKey, workflowJson, command.depthVideoUrl(), "depth_video.mp4");
        if (command.castingFaceUrls() != null && !command.castingFaceUrls().isEmpty()) {
            workflowJson = uploadAndRewriteAsset(
                    baseUrl, apiKey, workflowJson, command.castingFaceUrls().getFirst(), "casting_face.png");
        }

        try {
            JsonNode promptGraph = JSON.readTree(workflowJson);
            Map<String, Object> envelope = new LinkedHashMap<>();
            envelope.put("prompt", promptGraph);
            envelope.put("client_id", "nebula-scribe-" + command.jobId());
            String payload = JSON.writeValueAsString(envelope);

            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/prompt"))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8));
            applyAuthHeader(reqBuilder, apiKey);

            HttpResponse<String> resp = httpClient.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                log.warn("提交 ComfyUI 任务失败, jobId={}, status={}", command.jobId(), resp.statusCode());
                throw new BizException(HttpStatus.BAD_REQUEST,
                        "ComfyUI 拒绝提交任务（HTTP " + resp.statusCode() + "）：" + truncate(resp.body(), 240));
            }
            JsonNode root = JSON.readTree(resp.body());
            String promptId = root.path("prompt_id").asText("");
            if (!StringUtils.hasText(promptId)) {
                throw new BizException(HttpStatus.BAD_REQUEST, "ComfyUI 未返回有效 prompt_id");
            }
            log.info("ComfyUI 异步任务提交成功, jobId={}, promptId={}, workflow={}",
                    command.jobId(), promptId, command.workflowCode());
            return new VideoSubmitResult(promptId, "SUBMITTED", 12, workflowJson, "已提交至 ComfyUI 队列");
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("调用 ComfyUI /prompt 接口异常, jobId={}, baseUrl={}", command.jobId(), baseUrl, e);
            throw new BizException("连接 ComfyUI 失败：" + e.getMessage());
        }
    }

    /**
     * 轮询 ComfyUI {@code /history/{prompt_id}} 获取执行状态与首个生成的视频/图片下载链接
     *
     * @param externalTaskId  ComfyUI prompt_id
     * @param overrideBaseUrl 可选覆写服务地址
     * @param overrideApiKey  可选覆写密钥
     * @return 轮询结果
     */
    @Override
    public VideoPollResult poll(String externalTaskId, String overrideBaseUrl, String overrideApiKey) {
        String baseUrl = resolveBaseUrl(overrideBaseUrl);
        if (!StringUtils.hasText(baseUrl) || !StringUtils.hasText(externalTaskId)) {
            return new VideoPollResult("FAILED", 0, null, "video", "缺少 ComfyUI 地址或 prompt_id");
        }
        String apiKey = resolveApiKey(overrideApiKey);
        try {
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/history/" + URLEncoder.encode(externalTaskId, StandardCharsets.UTF_8)))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .GET();
            applyAuthHeader(reqBuilder, apiKey);

            HttpResponse<String> resp = httpClient.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                return new VideoPollResult("RUNNING", 30, null, "video", null);
            }
            JsonNode root = JSON.readTree(resp.body());
            JsonNode entry = root.path(externalTaskId);
            if (entry.isMissingNode() || entry.isNull()) {
                // 尚未进入历史记录，仍在排队或推理中
                return new VideoPollResult("RUNNING", 40, null, "video", null);
            }

            String statusStr = entry.path("status").path("status_str").asText("");
            if ("error".equalsIgnoreCase(statusStr)) {
                return new VideoPollResult("FAILED", 0, null, "video", "ComfyUI 工作流执行出错，请检查节点与模型文件");
            }

            JsonNode outputs = entry.path("outputs");
            if (outputs.isObject()) {
                VideoPollResult media = extractFirstOutput(baseUrl, outputs);
                if (media != null) {
                    return media;
                }
            }
            boolean completed = entry.path("status").path("completed").asBoolean(false);
            if (completed) {
                return new VideoPollResult("FAILED", 0, null, "video", "ComfyUI 已结束但未输出可下载的视频或图片节点");
            }
            return new VideoPollResult("RUNNING", 65, null, "video", null);
        } catch (Exception e) {
            log.warn("轮询 ComfyUI 任务失败, promptId={}, err={}", externalTaskId, e.getMessage());
            return new VideoPollResult("RUNNING", 45, null, "video", null);
        }
    }

    /**
     * 从 ComfyUI history outputs 中优先提取视频（gifs/videos），其次提取图片（images）直链
     *
     * @param baseUrl ComfyUI 根地址
     * @param outputs history.outputs 对象节点
     * @return 解析出的完成态结果或 null
     */
    private VideoPollResult extractFirstOutput(String baseUrl, JsonNode outputs) {
        VideoPollResult imageFallback = null;
        for (Map.Entry<String, JsonNode> nodeEntry : outputs.properties()) {
            JsonNode nodeOut = nodeEntry.getValue();
            for (String videoKey : new String[]{"gifs", "videos"}) {
                JsonNode arr = nodeOut.path(videoKey);
                if (arr.isArray() && !arr.isEmpty()) {
                    String url = buildViewUrl(baseUrl, arr.get(0));
                    if (StringUtils.hasText(url)) {
                        return new VideoPollResult("SUCCEEDED", 95, url, "video", null);
                    }
                }
            }
            JsonNode images = nodeOut.path("images");
            if (imageFallback == null && images.isArray() && !images.isEmpty()) {
                String url = buildViewUrl(baseUrl, images.get(0));
                if (StringUtils.hasText(url)) {
                    imageFallback = new VideoPollResult("SUCCEEDED", 95, url, "image", null);
                }
            }
        }
        return imageFallback;
    }

    /**
     * 拼装 ComfyUI {@code /view} 文件下载直链
     *
     * @param baseUrl ComfyUI 根地址
     * @param item    输出文件 JSON 对象
     * @return 完整下载 URL 或 null
     */
    private static String buildViewUrl(String baseUrl, JsonNode item) {
        String filename = item.path("filename").asText("");
        if (!StringUtils.hasText(filename)) {
            return null;
        }
        String subfolder = item.path("subfolder").asText("");
        String type = item.path("type").asText("output");
        return baseUrl + "/view?filename=" + URLEncoder.encode(filename, StandardCharsets.UTF_8)
                + "&subfolder=" + URLEncoder.encode(subfolder, StandardCharsets.UTF_8)
                + "&type=" + URLEncoder.encode(type, StandardCharsets.UTF_8);
    }

    /**
     * 若工作流内包含指定远端地址或 DataURI，则拉取并上传到 ComfyUI {@code /upload/image} 并替换为 ComfyUI 文件名
     *
     * @param baseUrl         ComfyUI 根地址
     * @param apiKey          鉴权密钥
     * @param workflowJson    当前工作流 JSON
     * @param assetUrl        原始素材 URL 或 DataURI
     * @param defaultFileName 默认文件名
     * @return 替换后的工作流 JSON
     */
    private String uploadAndRewriteAsset(String baseUrl,
                                         String apiKey,
                                         String workflowJson,
                                         String assetUrl,
                                         String defaultFileName) {
        if (!StringUtils.hasText(assetUrl) || !workflowJson.contains(assetUrl)) {
            return workflowJson;
        }
        try {
            byte[] bytes = fetchAssetBytes(assetUrl);
            if (bytes == null || bytes.length == 0) {
                return workflowJson;
            }
            String fileName = "nebula_" + UUID.randomUUID().toString().substring(0, 8) + "_" + defaultFileName;
            String uploadedName = uploadToComfyInput(baseUrl, apiKey, fileName, bytes);
            if (StringUtils.hasText(uploadedName)) {
                return workflowJson.replace(assetUrl, uploadedName);
            }
        } catch (Exception e) {
            log.warn("预上传资产至 ComfyUI 失败（将保留原 URL），file={}: {}", defaultFileName, e.getMessage());
        }
        return workflowJson;
    }

    /**
     * 拉取 HTTP(S) 素材或解码 DataURI 为字节数组
     *
     * @param assetUrl 素材地址
     * @return 字节数组或 null
     * @throws IOException          网络或 IO 异常
     * @throws InterruptedException 线程中断异常
     */
    private byte[] fetchAssetBytes(String assetUrl) throws IOException, InterruptedException {
        String trimmed = assetUrl.trim();
        if (trimmed.startsWith("data:")) {
            int comma = trimmed.indexOf(',');
            if (comma < 0) {
                return null;
            }
            return Base64.getDecoder().decode(trimmed.substring(comma + 1).replaceAll("\\s+", ""));
        }
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(trimmed))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .GET()
                    .build();
            HttpResponse<byte[]> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofByteArray());
            return resp.statusCode() >= 200 && resp.statusCode() < 300 ? resp.body() : null;
        }
        return null;
    }

    /**
     * 通过 multipart/form-data 上传素材至 ComfyUI {@code /upload/image}
     *
     * @param baseUrl  ComfyUI 根地址
     * @param apiKey   可选鉴权密钥
     * @param fileName 目标文件名
     * @param bytes    文件字节
     * @return ComfyUI 返回的已入库文件名
     * @throws IOException          IO 异常
     * @throws InterruptedException 中断异常
     */
    private String uploadToComfyInput(String baseUrl, String apiKey, String fileName, byte[] bytes)
            throws IOException, InterruptedException {
        String boundary = "----NebulaComfy" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"overwrite\"\r\n\r\ntrue\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"image\"; filename=\"" + fileName + "\"\r\n")
                .getBytes(StandardCharsets.UTF_8));
        out.write("Content-Type: application/octet-stream\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        out.write(bytes);
        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/upload/image"))
                .timeout(Duration.ofMillis(timeoutMs))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray()));
        applyAuthHeader(reqBuilder, apiKey);

        HttpResponse<String> resp = httpClient.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
            JsonNode node = JSON.readTree(resp.body());
            String name = node.path("name").asText("");
            String subfolder = node.path("subfolder").asText("");
            if (StringUtils.hasText(name)) {
                return StringUtils.hasText(subfolder) ? subfolder + "/" + name : name;
            }
        }
        return null;
    }

    /**
     * 解析最终生效的 ComfyUI 根地址（去掉末尾斜杠）
     *
     * @param overrideBaseUrl 可选覆写地址
     * @return 规范化根地址
     */
    private String resolveBaseUrl(String overrideBaseUrl) {
        String raw = StringUtils.hasText(overrideBaseUrl) ? overrideBaseUrl.trim() : defaultBaseUrl;
        while (raw.endsWith("/")) {
            raw = raw.substring(0, raw.length() - 1);
        }
        return raw;
    }

    /**
     * 解析最终生效的鉴权密钥
     *
     * @param overrideApiKey 可选覆写密钥
     * @return 密钥或空串
     */
    private String resolveApiKey(String overrideApiKey) {
        return StringUtils.hasText(overrideApiKey) ? overrideApiKey.trim() : defaultApiKey;
    }

    /**
     * 按需写入云端 ComfyUI 鉴权头
     *
     * @param builder 请求构造器
     * @param apiKey  密钥
     */
    private static void applyAuthHeader(HttpRequest.Builder builder, String apiKey) {
        if (StringUtils.hasText(apiKey)) {
            builder.header("Authorization", apiKey.toLowerCase().startsWith("bearer ") ? apiKey : "Bearer " + apiKey);
        }
    }

    /**
     * 截断超长文本避免错误提示溢出
     *
     * @param raw 原始文本
     * @param max 最大字符数
     * @return 截断后文本
     */
    private static String truncate(String raw, int max) {
        if (raw == null || raw.length() <= max) {
            return raw == null ? "" : raw;
        }
        return raw.substring(0, max) + "...";
    }
}
