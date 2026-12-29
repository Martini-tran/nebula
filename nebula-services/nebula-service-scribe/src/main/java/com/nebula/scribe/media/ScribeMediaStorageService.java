package com.nebula.scribe.media;

import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.common.oss.api.ObjectStorageService;
import com.nebula.scribe.service.ScribeUserAiConfigService;
import com.nebula.scribe.service.ScribeUserAiConfigService.ResolvedStorageConfig;
import com.nebula.scribe.service.impl.ScribeUserAiConfigServiceImpl;
import com.nebula.scribe.vo.ScribeMediaUploadVO;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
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
import org.apache.hc.core5.util.TimeValue;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 写作台图片与视频媒体存储服务
 * 1. 统一承接 Multipart 二进制流上传、MCP Base64/DataURI 上传与外部临时 URL 转存至 MinIO 公开桶
 * 2. 严格校验图片与视频魔数、体积上限及外链 SSRF 安全边界，防止非法载荷与内网探测
 * 3. 在未启用对象存储的本地开发环境下，为 4MB 以内小图提供 DataURI 降级，视频上传则明确提示启用 MinIO
 *
 * @date: 2026-12-27 17:48:00
 * @author xiangqian
 */
@Slf4j
@Service
public class ScribeMediaStorageService {

    /**
     * 允许的图片 MIME 白名单
     */
    private static final Set<String> IMAGE_MIMES = Set.of(
            "image/jpeg", "image/png", "image/webp", "image/gif");

    /**
     * 允许的视频 MIME 白名单
     */
    private static final Set<String> VIDEO_MIMES = Set.of(
            "video/mp4", "video/webm", "video/quicktime");

    /**
     * MIME 到文件扩展名映射
     */
    private static final Map<String, String> MIME_TO_EXT = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp",
            "image/gif", "gif",
            "video/mp4", "mp4",
            "video/webm", "webm",
            "video/quicktime", "mov");

    /**
     * 允许的业务分类白名单
     */
    private static final Set<String> ALLOWED_CATEGORIES = Set.of(
            "storyboard", "video", "casting", "cover");

    /**
     * 未启用 MinIO 时允许降级为内联 DataURI 的最大图片字节数（4MB）
     */
    private static final long MAX_INLINE_IMAGE_BYTES = 4L * 1024 * 1024;

    /**
     * 对象路径日期分片格式
     */
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    /**
     * 公共对象存储服务（可选装配，生产环境经 MinioAutoConfiguration 注入）
     */
    private final ObjectStorageService objectStorageService;

    /**
     * 目标公开桶名（默认 public）
     */
    private final String publicBucket;

    /**
     * 单张图片最大字节数（默认 20MB）
     */
    private final long maxImageBytes;

    /**
     * 单个视频最大字节数（默认 100MB）
     */
    private final long maxVideoBytes;

    /**
     * MCP Base64 直传解码后最大字节数（默认 15MB，更大视频请走 Multipart 接口）
     */
    private final long maxBase64Bytes;

    /**
     * 拉取远端外链转存所用的 HTTP 客户端
     */
    private final CloseableHttpClient httpClient;

    /**
     * 可选作者级动态存储配置服务（支持作者自定义七牛云或通用 S3 覆盖默认 MinIO）
     */
    private final ScribeUserAiConfigService userAiConfigService;

    /**
     * 构造写作台媒体存储服务
     *
     * @param storageProvider         对象存储服务提供器
     * @param userConfigProvider      作者级动态配置服务提供器
     * @param publicBucket            公开桶名称
     * @param maxImageBytes           图片体积上限（字节）
     * @param maxVideoBytes           视频体积上限（字节）
     * @param maxBase64Bytes          Base64 载荷体积上限（字节）
     */
    @Autowired
    public ScribeMediaStorageService(
            ObjectProvider<ObjectStorageService> storageProvider,
            ObjectProvider<ScribeUserAiConfigService> userConfigProvider,
            @Value("${nebula.scribe.media.public-bucket:public}") String publicBucket,
            @Value("${nebula.scribe.media.max-image-bytes:20971520}") long maxImageBytes,
            @Value("${nebula.scribe.media.max-video-bytes:104857600}") long maxVideoBytes,
            @Value("${nebula.scribe.media.max-base64-bytes:15728640}") long maxBase64Bytes) {
        this(storageProvider.getIfAvailable(), userConfigProvider.getIfAvailable(),
                publicBucket, maxImageBytes, maxVideoBytes, maxBase64Bytes,
                HttpClients.custom()
                        .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                                .setDefaultConnectionConfig(ConnectionConfig.custom()
                                        .setConnectTimeout(Timeout.ofSeconds(15))
                                        .setSocketTimeout(Timeout.ofSeconds(120))
                                        .setValidateAfterInactivity(TimeValue.ofSeconds(5))
                                        .build())
                                .build())
                        .evictExpiredConnections()
                        .evictIdleConnections(TimeValue.ofSeconds(20))
                        .build());
    }

    /**
     * 构造带自定义依赖的媒体存储服务（供单元测试注入）
     *
     * @param objectStorageService 对象存储服务（可为 null）
     * @param publicBucket         公开桶名称
     * @param maxImageBytes        图片体积上限（字节）
     * @param maxVideoBytes        视频体积上限（字节）
     * @param maxBase64Bytes       Base64 载荷体积上限（字节）
     * @param httpClient           HTTP 客户端
     */
    ScribeMediaStorageService(ObjectStorageService objectStorageService,
                              String publicBucket,
                              long maxImageBytes,
                              long maxVideoBytes,
                              long maxBase64Bytes,
                              CloseableHttpClient httpClient) {
        this(objectStorageService, null, publicBucket, maxImageBytes, maxVideoBytes, maxBase64Bytes, httpClient);
    }

    /**
     * 构造全量依赖媒体存储服务
     *
     * @param objectStorageService 对象存储服务（可为 null）
     * @param userAiConfigService  作者级动态配置服务（可为 null）
     * @param publicBucket         公开桶名称
     * @param maxImageBytes        图片体积上限（字节）
     * @param maxVideoBytes        视频体积上限（字节）
     * @param maxBase64Bytes       Base64 载荷体积上限（字节）
     * @param httpClient           HTTP 客户端
     */
    ScribeMediaStorageService(ObjectStorageService objectStorageService,
                              ScribeUserAiConfigService userAiConfigService,
                              String publicBucket,
                              long maxImageBytes,
                              long maxVideoBytes,
                              long maxBase64Bytes,
                              CloseableHttpClient httpClient) {
        this.objectStorageService = objectStorageService;
        this.userAiConfigService = userAiConfigService;
        this.publicBucket = StringUtils.hasText(publicBucket) ? publicBucket.trim() : "public";
        this.maxImageBytes = Math.max(1024 * 1024L, maxImageBytes);
        this.maxVideoBytes = Math.max(5L * 1024 * 1024, maxVideoBytes);
        this.maxBase64Bytes = Math.max(1024 * 1024L, maxBase64Bytes);
        this.httpClient = httpClient;
    }

    /**
     * 判断当前作者是否拥有可用的对象存储（优先作者自定义七牛/S3，否则看系统默认 MinIO）
     *
     * @return true 表示可直传对象存储
     */
    public boolean isObjectStorageEnabled() {
        if (resolveCustomStorage(UserContext.getUserId()) != null) {
            return true;
        }
        return objectStorageService != null;
    }

    /**
     * 处理 Multipart 二进制文件上传（支持前端上传组件与 MCP/CLI 客户端用 apikey 推送大视频）
     *
     * @param file     上传文件
     * @param userId   当前作者用户ID
     * @param workId   作品ID（可为空，归档至 shared）
     * @param category 业务分类（storyboard/video/casting/cover）
     * @return 上传结果视图
     */
    public ScribeMediaUploadVO uploadMultipart(MultipartFile file, Long userId, Long workId, String category) {
        if (file == null || file.isEmpty()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "上传文件不能为空");
        }
        String safeCategory = normalizeCategory(category);
        long size = file.getSize();
        if (size > maxVideoBytes) {
            throw new BizException(HttpStatus.BAD_REQUEST,
                    "文件体积超过上限（最大支持 " + (maxVideoBytes / (1024 * 1024)) + "MB）");
        }

        byte[] header = new byte[32];
        int headerLen;
        try (InputStream probe = file.getInputStream()) {
            headerLen = probe.read(header);
        } catch (IOException e) {
            throw new BizException(HttpStatus.BAD_REQUEST, "读取上传文件失败");
        }
        if (headerLen <= 0) {
            throw new BizException(HttpStatus.BAD_REQUEST, "上传文件内容为空");
        }

        String mimeType = resolveMimeType(header, headerLen, file.getContentType(), file.getOriginalFilename());
        String mediaKind = resolveMediaKind(mimeType);
        enforceSizeLimit(mediaKind, size);

        Integer width = null;
        Integer height = null;
        if ("image".equals(mediaKind) && size <= maxImageBytes) {
            try {
                byte[] imgBytes = file.getBytes();
                int[] dims = detectImageDimensions(imgBytes);
                if (dims != null) {
                    width = dims[0];
                    height = dims[1];
                }
                return storeBytes(imgBytes, mimeType, mediaKind, file.getOriginalFilename(),
                        userId, workId, safeCategory, width, height);
            } catch (IOException e) {
                throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "读取图片内容失败");
            }
        }

        // 视频流式直传：优先作者自定义对象存储（S3/七牛），否则走系统默认 MinIO
        ResolvedStorageConfig customStorage = resolveCustomStorage(userId);
        if (customStorage != null) {
            String fileName = normalizeFileName(file.getOriginalFilename(), mimeType);
            String objectKey = buildObjectKey(customStorage.pathPrefix(), userId, workId, safeCategory, mimeType);
            if ("s3".equals(customStorage.mode())) {
                try (InputStream in = file.getInputStream()) {
                    return uploadStreamToCustomS3(customStorage, in, size, objectKey, mimeType, mediaKind, safeCategory, fileName, null, null);
                } catch (BizException e) {
                    throw e;
                } catch (Exception e) {
                    throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "自定义 S3 流式上传视频失败: " + e.getMessage());
                }
            }
            if ("qiniu".equals(customStorage.mode())) {
                try {
                    return uploadBytesToQiniu(customStorage, file.getBytes(), objectKey, mimeType, mediaKind, safeCategory, fileName, null, null);
                } catch (BizException e) {
                    throw e;
                } catch (Exception e) {
                    throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "自定义七牛云上传视频失败: " + e.getMessage());
                }
            }
        }

        if (objectStorageService == null) {
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "当前节点未启用 MinIO 对象存储，请在「模型与存储」页面配置个人七牛云/S3 存储，或开启服务端 MinIO");
        }
        String fileName = normalizeFileName(file.getOriginalFilename(), mimeType);
        String objectKey = buildObjectKey("scribe", userId, workId, safeCategory, mimeType);
        long start = System.currentTimeMillis();
        try (InputStream in = file.getInputStream()) {
            String url = objectStorageService.upload(publicBucket, in, objectKey, mimeType, size);
            log.info("写作台流式上传媒体到 MinIO 成功, userId={}, workId={}, kind={}, sizeBytes={}, costMs={}, key={}",
                    userId, workId, mediaKind, size, System.currentTimeMillis() - start, objectKey);
            return buildVo(url, objectKey, mediaKind, safeCategory, mimeType, fileName, size, null, null, "minio");
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("写作台流式上传媒体到 MinIO 失败, userId={}, workId={}, kind={}, sizeBytes={}",
                    userId, workId, mediaKind, size, e);
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "媒体上传对象存储失败，请稍后重试");
        }
    }

    /**
     * 将服务端本地合成的整集 MP4 文件流式上传至对象存储（优先作者自定义存储，否则走系统 MinIO）
     *
     * @param mp4File  本地 MP4 文件路径
     * @param fileName 目标文件名
     * @param userId   当前作者用户ID
     * @param workId   作品ID
     * @param category 业务分类（默认 video）
     * @return 上传结果视图
     */
    public ScribeMediaUploadVO uploadLocalVideoFile(Path mp4File,
                                                    String fileName,
                                                    Long userId,
                                                    Long workId,
                                                    String category) {
        if (mp4File == null || !Files.isRegularFile(mp4File)) {
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "合成视频文件不存在");
        }
        String safeCategory = normalizeCategory(category);
        String mimeType = "video/mp4";
        long size;
        try {
            size = Files.size(mp4File);
        } catch (IOException e) {
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "读取合成视频大小失败");
        }
        if (size <= 0) {
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "合成视频文件为空");
        }
        String safeName = normalizeFileName(fileName, mimeType);

        ResolvedStorageConfig customStorage = resolveCustomStorage(userId);
        if (customStorage != null) {
            String objectKey = buildObjectKey(customStorage.pathPrefix(), userId, workId, safeCategory, mimeType);
            if ("s3".equals(customStorage.mode())) {
                try (InputStream in = Files.newInputStream(mp4File)) {
                    return uploadStreamToCustomS3(customStorage, in, size, objectKey, mimeType, "video", safeCategory, safeName, null, null);
                } catch (BizException e) {
                    throw e;
                } catch (Exception e) {
                    throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "自定义 S3 上传整集成片失败: " + e.getMessage());
                }
            }
            if ("qiniu".equals(customStorage.mode())) {
                try {
                    return uploadBytesToQiniu(customStorage, Files.readAllBytes(mp4File), objectKey, mimeType, "video", safeCategory, safeName, null, null);
                } catch (BizException e) {
                    throw e;
                } catch (Exception e) {
                    throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "自定义七牛云上传整集成片失败: " + e.getMessage());
                }
            }
        }

        if (objectStorageService == null) {
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "当前节点未启用 MinIO 对象存储，请在「模型与存储」页面配置个人七牛云/S3 存储，或开启服务端 MinIO");
        }
        String objectKey = buildObjectKey("scribe", userId, workId, safeCategory, mimeType);
        long start = System.currentTimeMillis();
        try (InputStream in = Files.newInputStream(mp4File)) {
            String url = objectStorageService.upload(publicBucket, in, objectKey, mimeType, size);
            log.info("写作台整集成片上传 MinIO 成功, userId={}, workId={}, sizeBytes={}, costMs={}, key={}",
                    userId, workId, size, System.currentTimeMillis() - start, objectKey);
            return buildVo(url, objectKey, "video", safeCategory, mimeType, safeName, size, null, null, "minio");
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("写作台整集成片上传 MinIO 失败, userId={}, workId={}, sizeBytes={}", userId, workId, size, e);
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "整集成片上传对象存储失败，请稍后重试");
        }
    }

    /**
     * 处理 Base64 或 DataURI 编码的图片/短视频上传（供 MCP 工具直接调用）
     *
     * @param base64OrDataUri Base64 字符串或 {@code data:mime;base64,...}
     * @param fileName        可选原始文件名
     * @param declaredMime    可选显式声明的 MIME 类型
     * @param expectedKind    期望媒体类型（image/video，可空自动识别）
     * @param userId          当前作者用户ID
     * @param workId          作品ID
     * @param category        业务分类
     * @return 上传结果视图
     */
    public ScribeMediaUploadVO uploadBase64(String base64OrDataUri,
                                            String fileName,
                                            String declaredMime,
                                            String expectedKind,
                                            Long userId,
                                            Long workId,
                                            String category) {
        if (!StringUtils.hasText(base64OrDataUri)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "Base64 媒体内容不能为空");
        }
        String trimmed = base64OrDataUri.trim();
        String dataUriMime = null;
        String payload = trimmed;
        if (trimmed.startsWith("data:")) {
            int comma = trimmed.indexOf(',');
            if (comma < 0) {
                throw new BizException(HttpStatus.BAD_REQUEST, "DataURI 格式非法，缺少逗号分隔符");
            }
            String meta = trimmed.substring(5, comma);
            int semi = meta.indexOf(';');
            dataUriMime = (semi >= 0 ? meta.substring(0, semi) : meta).trim().toLowerCase(Locale.ROOT);
            payload = trimmed.substring(comma + 1);
        }

        String cleaned = payload.replaceAll("\\s+", "");
        long estimatedBytes = (long) (cleaned.length() * 3L / 4L);
        if (estimatedBytes > maxBase64Bytes + 1024) {
            throw new BizException(HttpStatus.BAD_REQUEST,
                    "MCP Base64 载荷超过 " + (maxBase64Bytes / (1024 * 1024))
                            + "MB 上限，大视频请直接调用 POST /api/scribe/media/upload（附带 apikey 请求头）流式上传");
        }

        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(cleaned);
        } catch (IllegalArgumentException e) {
            throw new BizException(HttpStatus.BAD_REQUEST, "Base64 内容解码失败");
        }
        if (bytes.length == 0) {
            throw new BizException(HttpStatus.BAD_REQUEST, "解码后的媒体内容为空");
        }
        if (bytes.length > maxBase64Bytes) {
            throw new BizException(HttpStatus.BAD_REQUEST,
                    "MCP Base64 载荷超过 " + (maxBase64Bytes / (1024 * 1024)) + "MB 上限，请改用 Multipart 接口上传");
        }

        String hintMime = StringUtils.hasText(dataUriMime) ? dataUriMime : declaredMime;
        String mimeType = resolveMimeType(bytes, Math.min(bytes.length, 32), hintMime, fileName);
        String mediaKind = resolveMediaKind(mimeType);
        if (StringUtils.hasText(expectedKind) && !expectedKind.equalsIgnoreCase(mediaKind)) {
            throw new BizException(HttpStatus.BAD_REQUEST,
                    "媒体类型不匹配：期望 " + expectedKind + "，实际识别为 " + mimeType);
        }
        enforceSizeLimit(mediaKind, bytes.length);

        Integer width = null;
        Integer height = null;
        if ("image".equals(mediaKind)) {
            int[] dims = detectImageDimensions(bytes);
            if (dims != null) {
                width = dims[0];
                height = dims[1];
            }
        }
        return storeBytes(bytes, mimeType, mediaKind, fileName, userId, workId, normalizeCategory(category), width, height);
    }

    /**
     * 拉取外部 HTTP(S) 图片或视频并永久转存到站内 MinIO（防止第三方生图/生视频临时链接过期失效）
     *
     * @param externalUrl  外部 URL（http/https）
     * @param expectedKind 期望媒体类型（image/video，可空）
     * @param userId       当前作者用户ID
     * @param workId       作品ID
     * @param category     业务分类
     * @return 转存后的媒体上传结果
     */
    public ScribeMediaUploadVO persistRemoteUrl(String externalUrl,
                                                String expectedKind,
                                                Long userId,
                                                Long workId,
                                                String category) {
        if (!StringUtils.hasText(externalUrl)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "远端媒体 URL 不能为空");
        }
        String trimmed = externalUrl.trim();
        validatePublicHttpUrl(trimmed);

        long limit = "image".equalsIgnoreCase(expectedKind) ? maxImageBytes : maxVideoBytes;
        HttpGet get = new HttpGet(trimmed);
        get.setConfig(RequestConfig.custom()
                .setResponseTimeout(Timeout.ofSeconds(120))
                .setConnectionRequestTimeout(Timeout.ofSeconds(15))
                .build());
        get.setHeader("User-Agent", "nebula-scribe-media/1.0");

        DownloadedMedia downloaded;
        long start = System.currentTimeMillis();
        try {
            downloaded = httpClient.execute(get, response -> {
                int code = response.getCode();
                if (code < 200 || code >= 300) {
                    throw new BizException(HttpStatus.BAD_REQUEST, "下载远端媒体失败（HTTP " + code + "）");
                }
                HttpEntity entity = response.getEntity();
                if (entity == null) {
                    throw new BizException(HttpStatus.BAD_REQUEST, "远端媒体响应体为空");
                }
                long contentLen = entity.getContentLength();
                if (contentLen > limit) {
                    throw new BizException(HttpStatus.BAD_REQUEST,
                            "远端媒体体积超过上限（" + (limit / (1024 * 1024)) + "MB）");
                }
                ByteArrayOutputStream out = new ByteArrayOutputStream(contentLen > 0 && contentLen < 8_000_000 ? (int) contentLen : 65536);
                byte[] buf = new byte[16384];
                long total = 0;
                try (InputStream in = entity.getContent()) {
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        total += n;
                        if (total > limit) {
                            throw new BizException(HttpStatus.BAD_REQUEST,
                                    "远端媒体体积超过上限（" + (limit / (1024 * 1024)) + "MB）");
                        }
                        out.write(buf, 0, n);
                    }
                }
                String ct = entity.getContentType();
                if (ct != null && ct.contains(";")) {
                    ct = ct.substring(0, ct.indexOf(';')).trim();
                }
                return new DownloadedMedia(out.toByteArray(), ct);
            });
        } catch (BizException e) {
            throw e;
        } catch (IOException e) {
            log.warn("下载远端媒体转存失败, url={}, err={}", trimmed, e.getMessage());
            throw new BizException(HttpStatus.BAD_REQUEST, "下载远端媒体超时或连接失败: " + e.getMessage());
        }

        if (downloaded.bytes().length == 0) {
            throw new BizException(HttpStatus.BAD_REQUEST, "下载到的远端媒体内容为空");
        }
        String pathFileName = extractFileNameFromUrl(trimmed);
        String mimeType = resolveMimeType(downloaded.bytes(), Math.min(downloaded.bytes().length, 32),
                downloaded.contentType(), pathFileName);
        String mediaKind = resolveMediaKind(mimeType);
        if (StringUtils.hasText(expectedKind) && !expectedKind.equalsIgnoreCase(mediaKind)) {
            throw new BizException(HttpStatus.BAD_REQUEST,
                    "远端媒体类型不匹配：期望 " + expectedKind + "，实际为 " + mimeType);
        }
        enforceSizeLimit(mediaKind, downloaded.bytes().length);

        Integer width = null;
        Integer height = null;
        if ("image".equals(mediaKind)) {
            int[] dims = detectImageDimensions(downloaded.bytes());
            if (dims != null) {
                width = dims[0];
                height = dims[1];
            }
        }
        log.info("远端媒体拉取完成准备转存, userId={}, workId={}, kind={}, sizeBytes={}, fetchMs={}",
                userId, workId, mediaKind, downloaded.bytes().length, System.currentTimeMillis() - start);
        return storeBytes(downloaded.bytes(), mimeType, mediaKind, pathFileName,
                userId, workId, normalizeCategory(category), width, height);
    }

    /**
     * 将校验通过的字节数组写入 MinIO（或在未启用 MinIO 时对小图降级为 DataURI）
     *
     * @param bytes     文件内容字节
     * @param mimeType  MIME 类型
     * @param mediaKind 媒体大类（image/video）
     * @param origName  原始文件名
     * @param userId    用户ID
     * @param workId    作品ID
     * @param category  业务分类
     * @param width     图片宽
     * @param height    图片高
     * @return 上传结果视图
     */
    private ScribeMediaUploadVO storeBytes(byte[] bytes,
                                           String mimeType,
                                           String mediaKind,
                                           String origName,
                                           Long userId,
                                           Long workId,
                                           String category,
                                           Integer width,
                                           Integer height) {
        String fileName = normalizeFileName(origName, mimeType);
        ResolvedStorageConfig customStorage = resolveCustomStorage(userId);
        if (customStorage != null) {
            String objectKey = buildObjectKey(customStorage.pathPrefix(), userId, workId, category, mimeType);
            if ("qiniu".equals(customStorage.mode())) {
                return uploadBytesToQiniu(customStorage, bytes, objectKey, mimeType, mediaKind, category, fileName, width, height);
            }
            if ("s3".equals(customStorage.mode())) {
                try (ByteArrayInputStream in = new ByteArrayInputStream(bytes)) {
                    return uploadStreamToCustomS3(customStorage, in, bytes.length, objectKey, mimeType, mediaKind, category, fileName, width, height);
                } catch (BizException e) {
                    throw e;
                } catch (Exception e) {
                    throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "写入自定义 S3 失败: " + e.getMessage());
                }
            }
        }

        if (objectStorageService != null) {
            String objectKey = buildObjectKey("scribe", userId, workId, category, mimeType);
            long start = System.currentTimeMillis();
            try (ByteArrayInputStream in = new ByteArrayInputStream(bytes)) {
                String url = objectStorageService.upload(publicBucket, in, objectKey, mimeType, bytes.length);
                log.info("写作台上传媒体到 MinIO 成功, userId={}, workId={}, kind={}, sizeBytes={}, costMs={}, key={}",
                        userId, workId, mediaKind, bytes.length, System.currentTimeMillis() - start, objectKey);
                return buildVo(url, objectKey, mediaKind, category, mimeType, fileName, bytes.length, width, height, "minio");
            } catch (Exception e) {
                log.error("写作台上传媒体到 MinIO 失败, userId={}, workId={}, kind={}, sizeBytes={}",
                        userId, workId, mediaKind, bytes.length, e);
                throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "媒体写入对象存储失败，请稍后重试");
            }
        }

        if ("image".equals(mediaKind) && bytes.length <= MAX_INLINE_IMAGE_BYTES) {
            String dataUri = "data:" + mimeType + ";base64," + Base64.getEncoder().encodeToString(bytes);
            log.info("对象存储未启用，图片降级返回内联 DataURI, userId={}, workId={}, sizeBytes={}",
                    userId, workId, bytes.length);
            return buildVo(dataUri, null, mediaKind, category, mimeType, fileName, bytes.length, width, height, "inline_data_uri");
        }
        throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR,
                "当前节点未启用 MinIO 对象存储，无法持久化该" + ("video".equals(mediaKind) ? "视频" : "大尺寸图片") + "文件");
    }

    /**
     * 组装返回视图对象
     *
     * @param url         访问 URL
     * @param objectKey   对象键
     * @param mediaKind   媒体大类
     * @param category    业务分类
     * @param contentType MIME 类型
     * @param fileName    文件名
     * @param sizeBytes   字节数
     * @param width       宽
     * @param height      高
     * @param storage     存储方式
     * @return 媒体上传结果视图
     */
    private static ScribeMediaUploadVO buildVo(String url,
                                               String objectKey,
                                               String mediaKind,
                                               String category,
                                               String contentType,
                                               String fileName,
                                               long sizeBytes,
                                               Integer width,
                                               Integer height,
                                               String storage) {
        ScribeMediaUploadVO vo = new ScribeMediaUploadVO();
        vo.setUrl(url);
        vo.setObjectKey(objectKey);
        vo.setMediaKind(mediaKind);
        vo.setCategory(category);
        vo.setContentType(contentType);
        vo.setFileName(fileName);
        vo.setSizeBytes(sizeBytes);
        vo.setWidth(width);
        vo.setHeight(height);
        vo.setStorage(storage);
        return vo;
    }

    /**
     * 按前缀/用户/作品/分类/日期生成对象存储路径
     *
     * @param prefix   路径前缀（默认 scribe）
     * @param userId   用户ID
     * @param workId   作品ID
     * @param category 分类
     * @param mimeType MIME 类型
     * @return 对象路径
     */
    private static String buildObjectKey(String prefix, Long userId, Long workId, String category, String mimeType) {
        String ext = MIME_TO_EXT.getOrDefault(mimeType, "bin");
        String safePrefix = StringUtils.hasText(prefix)
                ? prefix.trim().replaceAll("^/+|/+$", "")
                : "scribe";
        if (!StringUtils.hasText(safePrefix)) {
            safePrefix = "scribe";
        }
        String workSeg = workId != null ? String.valueOf(workId) : "shared";
        String userSeg = userId != null ? String.valueOf(userId) : "anon";
        String day = LocalDate.now().format(DATE_FMT);
        String uid = UUID.randomUUID().toString().replace("-", "");
        return safePrefix + "/" + userSeg + "/" + workSeg + "/" + category + "/" + day + "/" + uid + "." + ext;
    }

    /**
     * 解析指定作者的自定义对象存储配置
     *
     * @param userId 作者用户ID
     * @return 自定义存储配置或 null
     */
    private ResolvedStorageConfig resolveCustomStorage(Long userId) {
        if (userAiConfigService == null || userId == null) {
            return null;
        }
        return userAiConfigService.resolveCustomStorage(userId);
    }

    /**
     * 使用作者自定义 S3 兼容存储（腾讯云 COS / 阿里云 OSS / Cloudflare R2 / 自建 MinIO）流式上传
     *
     * @param cfg       作者自定义存储配置
     * @param in        输入流
     * @param size      字节大小
     * @param objectKey 目标对象键
     * @param mimeType  MIME 类型
     * @param mediaKind 媒体大类
     * @param category  业务分类
     * @param fileName  文件名
     * @param width     图片宽
     * @param height    图片高
     * @return 上传结果视图
     */
    private ScribeMediaUploadVO uploadStreamToCustomS3(ResolvedStorageConfig cfg,
                                                       InputStream in,
                                                       long size,
                                                       String objectKey,
                                                       String mimeType,
                                                       String mediaKind,
                                                       String category,
                                                       String fileName,
                                                       Integer width,
                                                       Integer height) {
        long start = System.currentTimeMillis();
        String ep = trimTrailingSlash(cfg.endpoint());
        try {
            MinioClient.Builder builder = MinioClient.builder()
                    .endpoint(ep)
                    .credentials(cfg.accessKey(), cfg.secretKey());
            if (StringUtils.hasText(cfg.region())) {
                builder.region(cfg.region());
            }
            MinioClient client = builder.build();
            client.setTimeout(15000, 300000, 300000);
            client.putObject(PutObjectArgs.builder()
                    .bucket(cfg.bucket())
                    .object(objectKey)
                    .contentType(mimeType)
                    .stream(in, size, -1)
                    .build());
            String baseDomain = StringUtils.hasText(cfg.publicDomain())
                    ? trimTrailingSlash(cfg.publicDomain())
                    : ep + "/" + cfg.bucket();
            String url = baseDomain + "/" + objectKey;
            log.info("写作台上传媒体至作者自定义 S3 成功, bucket={}, kind={}, sizeBytes={}, costMs={}, key={}",
                    cfg.bucket(), mediaKind, size, System.currentTimeMillis() - start, objectKey);
            return buildVo(url, objectKey, mediaKind, category, mimeType, fileName, size, width, height, "s3");
        } catch (Exception e) {
            log.error("写作台上传媒体至作者自定义 S3 失败, bucket={}, kind={}, sizeBytes={}",
                    cfg.bucket(), mediaKind, size, e);
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "写入自定义 S3 存储失败: " + e.getMessage());
        }
    }

    /**
     * 使用纯 JDK HMAC-SHA1 PutPolicy 签名上传至作者自定义七牛云 Kodo 空间
     *
     * @param cfg       作者自定义七牛云配置
     * @param bytes     文件内容字节
     * @param objectKey 目标对象键
     * @param mimeType  MIME 类型
     * @param mediaKind 媒体大类
     * @param category  业务分类
     * @param fileName  文件名
     * @param width     图片宽
     * @param height    图片高
     * @return 上传结果视图
     */
    private ScribeMediaUploadVO uploadBytesToQiniu(ResolvedStorageConfig cfg,
                                                   byte[] bytes,
                                                   String objectKey,
                                                   String mimeType,
                                                   String mediaKind,
                                                   String category,
                                                   String fileName,
                                                   Integer width,
                                                   Integer height) {
        long start = System.currentTimeMillis();
        String uploadHost = StringUtils.hasText(cfg.endpoint())
                ? trimTrailingSlash(cfg.endpoint())
                : ScribeUserAiConfigServiceImpl.QINIU_REGION_UPLOAD_HOSTS
                        .getOrDefault(cfg.region(), "https://up-z0.qiniup.com");
        String uploadToken = buildQiniuUploadToken(cfg.accessKey(), cfg.secretKey(), cfg.bucket(), objectKey);
        String boundary = "----NebulaScribeQiniu" + UUID.randomUUID().toString().replace("-", "");

        ByteArrayOutputStream out = new ByteArrayOutputStream(bytes.length + 1024);
        try {
            writeMultipartField(out, boundary, "token", uploadToken);
            writeMultipartField(out, boundary, "key", objectKey);
            out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + fileName + "\"\r\n")
                    .getBytes(StandardCharsets.UTF_8));
            out.write(("Content-Type: " + mimeType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(bytes);
            out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "组装七牛云上传表单失败");
        }

        HttpPost post = new HttpPost(uploadHost);
        post.setConfig(RequestConfig.custom()
                .setResponseTimeout(Timeout.ofSeconds(180))
                .setConnectionRequestTimeout(Timeout.ofSeconds(15))
                .build());
        post.setEntity(new ByteArrayEntity(
                out.toByteArray(),
                ContentType.create("multipart/form-data",
                        new org.apache.hc.core5.http.message.BasicNameValuePair("boundary", boundary))));
        try {
            httpClient.execute(post, response -> {
                int code = response.getCode();
                String body = response.getEntity() != null
                        ? EntityUtils.toString(response.getEntity(), StandardCharsets.UTF_8) : "";
                if (code < 200 || code >= 300) {
                    log.warn("七牛云上传返回异常状态, status={}, body={}", code, body);
                    throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR,
                            "七牛云上传失败（HTTP " + code + "）：" + (body.length() > 160 ? body.substring(0, 160) : body));
                }
                return null;
            });
        } catch (BizException e) {
            throw e;
        } catch (IOException e) {
            log.error("七牛云上传网络异常, host={}, bucket={}", uploadHost, cfg.bucket(), e);
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "七牛云上传网络超时或连接中断");
        }

        String publicUrl = trimTrailingSlash(cfg.publicDomain()) + "/" + objectKey;
        log.info("写作台上传媒体至作者自定义七牛云成功, bucket={}, kind={}, sizeBytes={}, costMs={}, key={}",
                cfg.bucket(), mediaKind, bytes.length, System.currentTimeMillis() - start, objectKey);
        return buildVo(publicUrl, objectKey, mediaKind, category, mimeType, fileName, bytes.length, width, height, "qiniu");
    }

    /**
     * 生成七牛云 Kodo 标准上传凭证（HMAC-SHA1 + URL-Safe Base64）
     *
     * @param accessKey AccessKey
     * @param secretKey SecretKey
     * @param bucket    空间名
     * @param key       目标对象键
     * @return 七牛上传 Token
     */
    static String buildQiniuUploadToken(String accessKey, String secretKey, String bucket, String key) {
        long deadline = Instant.now().getEpochSecond() + 3600L;
        String scope = bucket + ":" + key;
        String escapedScope = scope.replace("\\", "\\\\").replace("\"", "\\\"");
        String putPolicy = "{\"scope\":\"" + escapedScope + "\",\"deadline\":" + deadline + "}";
        String encodedPolicy = Base64.getUrlEncoder().encodeToString(putPolicy.getBytes(StandardCharsets.UTF_8));
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secretKey.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            byte[] sign = mac.doFinal(encodedPolicy.getBytes(StandardCharsets.UTF_8));
            String encodedSign = Base64.getUrlEncoder().encodeToString(sign);
            return accessKey + ":" + encodedSign + ":" + encodedPolicy;
        } catch (Exception e) {
            throw new IllegalStateException("生成七牛云上传凭证失败", e);
        }
    }

    /**
     * 写入单个 multipart 表单文本字段
     *
     * @param out      输出流
     * @param boundary 分隔边界
     * @param name     字段名
     * @param value    字段值
     * @throws IOException 写入异常
     */
    private static void writeMultipartField(ByteArrayOutputStream out, String boundary, String name, String value)
            throws IOException {
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(value.getBytes(StandardCharsets.UTF_8));
        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 去除 URL 末尾多余斜杠
     *
     * @param raw 原始 URL
     * @return 规范化 URL
     */
    private static String trimTrailingSlash(String raw) {
        String s = raw.trim();
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    /**
     * 规范化业务分类
     *
     * @param category 原始分类
     * @return 合法分类编码
     */
    private static String normalizeCategory(String category) {
        if (!StringUtils.hasText(category)) {
            return "storyboard";
        }
        String norm = category.trim().toLowerCase(Locale.ROOT);
        return ALLOWED_CATEGORIES.contains(norm) ? norm : "storyboard";
    }

    /**
     * 规范化展示用文件名
     *
     * @param originalName 原始文件名
     * @param mimeType     MIME 类型
     * @return 清洗后的文件名
     */
    private static String normalizeFileName(String originalName, String mimeType) {
        String ext = MIME_TO_EXT.getOrDefault(mimeType, "bin");
        if (!StringUtils.hasText(originalName)) {
            return "media-" + UUID.randomUUID().toString().substring(0, 8) + "." + ext;
        }
        String base = originalName.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        if (slash >= 0) {
            base = base.substring(slash + 1);
        }
        base = base.replaceAll("[^a-zA-Z0-9._\\-\\u4e00-\\u9fa5]", "_");
        if (base.length() > 96) {
            base = base.substring(base.length() - 96);
        }
        return StringUtils.hasText(base) ? base : "media." + ext;
    }

    /**
     * 基于文件魔数优先识别真实图片/视频 MIME，并结合声明与后缀校验白名单
     *
     * @param header       文件头部字节
     * @param len          有效头部长度
     * @param declaredMime 声明的 Content-Type
     * @param fileName     文件名
     * @return 白名单内的标准 MIME 类型
     */
    static String resolveMimeType(byte[] header, int len, String declaredMime, String fileName) {
        String sniffed = sniffMagicMime(header, len);
        if (sniffed != null) {
            return sniffed;
        }
        String normalizedDeclared = normalizeMime(declaredMime);
        if (normalizedDeclared != null && (IMAGE_MIMES.contains(normalizedDeclared) || VIDEO_MIMES.contains(normalizedDeclared))) {
            return normalizedDeclared;
        }
        String byExt = mimeFromFileName(fileName);
        if (byExt != null) {
            return byExt;
        }
        throw new BizException(HttpStatus.BAD_REQUEST,
                "不支持的媒体格式，仅支持图片（JPEG/PNG/WebP/GIF）与视频（MP4/WebM/MOV）");
    }

    /**
     * 通过文件头部魔数探测图片或视频类型
     *
     * @param b   头部字节数组
     * @param len 有效字节数
     * @return 识别出的 MIME，无法识别返回 null
     */
    static String sniffMagicMime(byte[] b, int len) {
        if (b == null || len < 4) {
            return null;
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (len >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47) {
            return "image/png";
        }
        // JPEG: FF D8 FF
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        // GIF87a / GIF89a
        if (len >= 6 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8') {
            return "image/gif";
        }
        // WebP: RIFF....WEBP
        if (len >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        // WebM / EBML: 1A 45 DF A3
        if ((b[0] & 0xFF) == 0x1A && (b[1] & 0xFF) == 0x45 && (b[2] & 0xFF) == 0xDF && (b[3] & 0xFF) == 0xA3) {
            return "video/webm";
        }
        // ISO BMFF (MP4 / QuickTime MOV): offset 4 == "ftyp"
        if (len >= 12 && b[4] == 'f' && b[5] == 't' && b[6] == 'y' && b[7] == 'p') {
            String brand = new String(b, 8, 4, java.nio.charset.StandardCharsets.US_ASCII);
            if ("qt  ".equals(brand)) {
                return "video/quicktime";
            }
            return "video/mp4";
        }
        return null;
    }

    /**
     * 规范化 MIME 字符串
     *
     * @param raw 原始 Content-Type
     * @return 小写标准 MIME
     */
    private static String normalizeMime(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String ct = raw.trim().toLowerCase(Locale.ROOT);
        int semi = ct.indexOf(';');
        if (semi >= 0) {
            ct = ct.substring(0, semi).trim();
        }
        if ("image/jpg".equals(ct)) {
            return "image/jpeg";
        }
        return ct;
    }

    /**
     * 按扩展名回退推断 MIME 类型
     *
     * @param fileName 文件名
     * @return MIME 类型或 null
     */
    private static String mimeFromFileName(String fileName) {
        if (!StringUtils.hasText(fileName)) {
            return null;
        }
        String lower = fileName.trim().toLowerCase(Locale.ROOT);
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".webp")) {
            return "image/webp";
        }
        if (lower.endsWith(".gif")) {
            return "image/gif";
        }
        if (lower.endsWith(".mp4") || lower.endsWith(".m4v")) {
            return "video/mp4";
        }
        if (lower.endsWith(".webm")) {
            return "video/webm";
        }
        if (lower.endsWith(".mov")) {
            return "video/quicktime";
        }
        return null;
    }

    /**
     * 根据 MIME 归类为 image 或 video
     *
     * @param mimeType MIME 类型
     * @return image 或 video
     */
    private static String resolveMediaKind(String mimeType) {
        if (IMAGE_MIMES.contains(mimeType)) {
            return "image";
        }
        if (VIDEO_MIMES.contains(mimeType)) {
            return "video";
        }
        throw new BizException(HttpStatus.BAD_REQUEST, "不支持的媒体 MIME 类型: " + mimeType);
    }

    /**
     * 按媒体大类校验文件体积上限
     *
     * @param mediaKind 媒体大类
     * @param sizeBytes 字节数
     */
    private void enforceSizeLimit(String mediaKind, long sizeBytes) {
        long limit = "image".equals(mediaKind) ? maxImageBytes : maxVideoBytes;
        if (sizeBytes > limit) {
            throw new BizException(HttpStatus.BAD_REQUEST,
                    ("image".equals(mediaKind) ? "图片" : "视频") + "体积超过上限（最大 " + (limit / (1024 * 1024)) + "MB）");
        }
    }

    /**
     * 校验远端 URL 协议与目标主机，防止 SSRF 访问内网或回环地址
     *
     * @param rawUrl 外部 URL
     */
    private static void validatePublicHttpUrl(String rawUrl) {
        URI uri;
        try {
            uri = URI.create(rawUrl);
        } catch (Exception e) {
            throw new BizException(HttpStatus.BAD_REQUEST, "媒体链接格式无效");
        }
        String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "仅支持 http 或 https 媒体链接");
        }
        String host = uri.getHost();
        if (!StringUtils.hasText(host)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "媒体链接缺少有效主机名");
        }
        try {
            for (InetAddress addr : InetAddress.getAllByName(host)) {
                if (addr.isAnyLocalAddress()
                        || addr.isLoopbackAddress()
                        || addr.isLinkLocalAddress()
                        || addr.isSiteLocalAddress()
                        || addr.isMulticastAddress()) {
                    throw new BizException(HttpStatus.BAD_REQUEST, "不允许拉取内网或受限网段媒体地址");
                }
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException(HttpStatus.BAD_REQUEST, "无法解析远端媒体主机地址");
        }
    }

    /**
     * 从 URL 路径末段提取文件名
     *
     * @param url 远端地址
     * @return 文件名或 null
     */
    private static String extractFileNameFromUrl(String url) {
        try {
            String path = URI.create(url).getPath();
            if (!StringUtils.hasText(path)) {
                return null;
            }
            int slash = path.lastIndexOf('/');
            String seg = slash >= 0 ? path.substring(slash + 1) : path;
            return StringUtils.hasText(seg) ? seg : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 从 PNG 或 JPEG 字节头解析像素宽高
     *
     * @param bytes 图片字节数组
     * @return [width, height] 或 null
     */
    static int[] detectImageDimensions(byte[] bytes) {
        if (bytes == null || bytes.length < 24) {
            return null;
        }
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47) {
            int w = ((bytes[16] & 0xFF) << 24) | ((bytes[17] & 0xFF) << 16)
                    | ((bytes[18] & 0xFF) << 8) | (bytes[19] & 0xFF);
            int h = ((bytes[20] & 0xFF) << 24) | ((bytes[21] & 0xFF) << 16)
                    | ((bytes[22] & 0xFF) << 8) | (bytes[23] & 0xFF);
            return (w > 0 && h > 0) ? new int[]{w, h} : null;
        }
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
     * 内部远端媒体下载结果载体
     * 1. 打包远端响应的二进制字节与 Content-Type 头
     *
     * @param bytes       媒体二进制字节
     * @param contentType 上游响应 Content-Type
     * @date: 2026-12-27 17:48:00
     * @author xiangqian
     */
    private record DownloadedMedia(
            /**
             * 媒体二进制字节
             */
            byte[] bytes,
            /**
             * 上游响应 Content-Type
             */
            String contentType
    ) {
    }
}
