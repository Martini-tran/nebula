package com.nebula.common.media.storage;

import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.exception.BizException;
import com.nebula.common.media.util.MediaFormatUtils;
import com.nebula.common.oss.api.ObjectStorageService;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.StringUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 公共图片与视频媒体存储服务
 * 1. 统一承接二进制流上传、本地合成视频上传、Base64/DataURI 上传与外部临时 URL 转存至对象存储
 * 2. 优先路由至用户级自定义对象存储（七牛云 / S3），未配置时自动写入平台默认 MinIO，并支持本地小图 DataURI 降级
 * 3. 内置魔数格式校验、图片尺寸解析、体积上限与公网 SSRF 安全拦截，供短剧与电商服务共享
 *
 * @date: 2026-12-31 09:56:00
 * @author xiangqian
 */
public class MediaStorageService {

    /**
     * 日志记录器
     */
    private static final Logger log = LoggerFactory.getLogger(MediaStorageService.class);

    /**
     * 对象路径日期分片格式
     */
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    /**
     * 平台默认对象存储服务（可为 null，未启用 MinIO 时触发降级或报错）
     */
    private final ObjectStorageService objectStorageService;

    /**
     * 可选用户级自定义对象存储解析器（BYOK 扩展点）
     */
    private final CustomStorageConfigResolver customStorageResolver;

    /**
     * 媒体存储配置属性
     */
    private final MediaStorageProperties properties;

    /**
     * 远端转存与七牛上传共用的 HTTP 客户端
     */
    private final CloseableHttpClient httpClient;

    /**
     * 构造默认 HTTP 客户端的媒体存储服务
     *
     * @param objectStorageService  平台对象存储服务（可为 null）
     * @param customStorageResolver 可选用户级自定义存储解析器（可为 null）
     * @param properties            媒体存储配置属性
     */
    public MediaStorageService(ObjectStorageService objectStorageService,
                               CustomStorageConfigResolver customStorageResolver,
                               MediaStorageProperties properties) {
        this(objectStorageService, customStorageResolver, properties, createDefaultHttpClient());
    }

    /**
     * 构造带自定义 HTTP 客户端的媒体存储服务（供单元测试注入）
     *
     * @param objectStorageService  平台对象存储服务（可为 null）
     * @param customStorageResolver 可选用户级自定义存储解析器（可为 null）
     * @param properties            媒体存储配置属性
     * @param httpClient            HTTP 客户端实例
     */
    public MediaStorageService(ObjectStorageService objectStorageService,
                               CustomStorageConfigResolver customStorageResolver,
                               MediaStorageProperties properties,
                               CloseableHttpClient httpClient) {
        this.objectStorageService = objectStorageService;
        this.customStorageResolver = customStorageResolver;
        this.properties = properties != null ? properties : new MediaStorageProperties();
        this.httpClient = httpClient;
    }

    /**
     * 创建具备连接池与空闲回收策略的默认 HTTP 客户端
     *
     * @return HTTP 客户端实例
     */
    public static CloseableHttpClient createDefaultHttpClient() {
        return HttpClients.custom()
                .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                        .setDefaultConnectionConfig(ConnectionConfig.custom()
                                .setConnectTimeout(Timeout.ofSeconds(15))
                                .setSocketTimeout(Timeout.ofSeconds(120))
                                .setValidateAfterInactivity(TimeValue.ofSeconds(5))
                                .build())
                        .build())
                .evictExpiredConnections()
                .evictIdleConnections(TimeValue.ofSeconds(20))
                .build();
    }

    /**
     * 判断指定用户当前是否拥有可用的对象存储（优先个人自定义七牛/S3，否则看平台默认 MinIO）
     *
     * @param userId 用户ID（可为空）
     * @return true 表示对象存储已就绪
     */
    public boolean isObjectStorageEnabled(Long userId) {
        if (resolveCustomStorage(userId) != null) {
            return true;
        }
        return objectStorageService != null;
    }

    /**
     * 流式上传二进制媒体文件（适配 MultipartFile 等外部流来源，大视频无需整包加载内存）
     *
     * @param streamSupplier   可重复打开的输入流提供器
     * @param size             文件字节大小
     * @param originalFilename 原始文件名
     * @param declaredMime     声明的 Content-Type
     * @param context          上传业务上下文
     * @return 上传结果视图
     */
    public MediaUploadResult uploadStream(CheckedInputStreamSupplier streamSupplier,
                                          long size,
                                          String originalFilename,
                                          String declaredMime,
                                          MediaUploadContext context) {
        if (streamSupplier == null || size <= 0) {
            throw new BizException(HttpStatus.BAD_REQUEST, "上传文件不能为空");
        }
        MediaUploadContext ctx = safeContext(context);
        String safeCategory = normalizeCategory(ctx.category(), ctx.allowedCategories());
        long maxVideo = Math.max(5L * 1024 * 1024, properties.getMaxVideoBytes());
        if (size > maxVideo) {
            throw new BizException(HttpStatus.BAD_REQUEST,
                    "文件体积超过上限（最大支持 " + (maxVideo / (1024 * 1024)) + "MB）");
        }

        byte[] header = new byte[32];
        int headerLen;
        try (InputStream probe = streamSupplier.openStream()) {
            headerLen = probe.read(header);
        } catch (IOException e) {
            throw new BizException(HttpStatus.BAD_REQUEST, "读取上传文件失败");
        }
        if (headerLen <= 0) {
            throw new BizException(HttpStatus.BAD_REQUEST, "上传文件内容为空");
        }

        String mimeType = MediaFormatUtils.resolveMimeType(header, headerLen, declaredMime, originalFilename);
        String mediaKind = MediaFormatUtils.resolveMediaKind(mimeType);
        enforceExpectedKind(ctx.expectedKind(), mediaKind, mimeType);
        enforceSizeLimit(mediaKind, size);

        long maxImage = Math.max(1024 * 1024L, properties.getMaxImageBytes());
        if ("image".equals(mediaKind) && size <= maxImage) {
            try (InputStream in = streamSupplier.openStream()) {
                byte[] imgBytes = in.readAllBytes();
                int[] dims = MediaFormatUtils.detectImageDimensions(imgBytes);
                Integer width = dims != null ? dims[0] : null;
                Integer height = dims != null ? dims[1] : null;
                return storeBytes(imgBytes, mimeType, mediaKind, originalFilename, ctx, safeCategory, width, height);
            } catch (IOException e) {
                throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "读取图片内容失败");
            }
        }

        // 视频流式直传：优先用户自定义对象存储（S3/七牛），否则走平台默认 MinIO
        CustomStorageConfig customStorage = resolveCustomStorage(ctx.userId());
        String fileName = MediaFormatUtils.normalizeFileName(originalFilename, mimeType);
        if (customStorage != null) {
            String objectKey = buildObjectKey(customStorage.pathPrefix(), ctx, safeCategory, mimeType);
            if ("s3".equals(customStorage.mode())) {
                try (InputStream in = streamSupplier.openStream()) {
                    return uploadStreamToCustomS3(customStorage, in, size, objectKey, mimeType, mediaKind, safeCategory, fileName, null, null);
                } catch (BizException e) {
                    throw e;
                } catch (Exception e) {
                    throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "自定义 S3 流式上传视频失败: " + e.getMessage());
                }
            }
            if ("qiniu".equals(customStorage.mode())) {
                try (InputStream in = streamSupplier.openStream()) {
                    return uploadBytesToQiniu(customStorage, in.readAllBytes(), objectKey, mimeType, mediaKind, safeCategory, fileName, null, null);
                } catch (BizException e) {
                    throw e;
                } catch (Exception e) {
                    throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "自定义七牛云上传视频失败: " + e.getMessage());
                }
            }
        }

        if (objectStorageService == null) {
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "当前节点未启用 MinIO 对象存储，请配置个人七牛云/S3 存储或开启服务端 MinIO");
        }
        String objectKey = buildObjectKey(ctx.namespace(), ctx, safeCategory, mimeType);
        long start = System.currentTimeMillis();
        try (InputStream in = streamSupplier.openStream()) {
            String url = objectStorageService.upload(resolvePublicBucket(), in, objectKey, mimeType, size);
            log.info("媒体流式上传 MinIO 成功, namespace={}, userId={}, scopeId={}, kind={}, sizeBytes={}, costMs={}, key={}",
                    ctx.namespace(), ctx.userId(), ctx.scopeId(), mediaKind, size, System.currentTimeMillis() - start, objectKey);
            return buildResult(url, objectKey, mediaKind, safeCategory, mimeType, fileName, size, null, null, "minio");
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("媒体流式上传 MinIO 失败, namespace={}, userId={}, scopeId={}, kind={}, sizeBytes={}",
                    ctx.namespace(), ctx.userId(), ctx.scopeId(), mediaKind, size, e);
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "媒体上传对象存储失败，请稍后重试");
        }
    }

    /**
     * 直接上传内存中的图片或视频字节数组
     *
     * @param bytes            媒体字节数组
     * @param originalFilename 原始文件名
     * @param declaredMime     声明 MIME 类型
     * @param context          上传业务上下文
     * @return 上传结果视图
     */
    public MediaUploadResult uploadBytes(byte[] bytes,
                                         String originalFilename,
                                         String declaredMime,
                                         MediaUploadContext context) {
        if (bytes == null || bytes.length == 0) {
            throw new BizException(HttpStatus.BAD_REQUEST, "上传媒体内容不能为空");
        }
        MediaUploadContext ctx = safeContext(context);
        String safeCategory = normalizeCategory(ctx.category(), ctx.allowedCategories());
        String mimeType = MediaFormatUtils.resolveMimeType(bytes, Math.min(bytes.length, 32), declaredMime, originalFilename);
        String mediaKind = MediaFormatUtils.resolveMediaKind(mimeType);
        enforceExpectedKind(ctx.expectedKind(), mediaKind, mimeType);
        enforceSizeLimit(mediaKind, bytes.length);

        Integer width = null;
        Integer height = null;
        if ("image".equals(mediaKind)) {
            int[] dims = MediaFormatUtils.detectImageDimensions(bytes);
            if (dims != null) {
                width = dims[0];
                height = dims[1];
            }
        }
        return storeBytes(bytes, mimeType, mediaKind, originalFilename, ctx, safeCategory, width, height);
    }

    /**
     * 将服务端本地合成的 MP4 视频文件流式上传至对象存储
     *
     * @param mp4File  本地 MP4 文件路径
     * @param fileName 目标文件名
     * @param context  上传业务上下文
     * @return 上传结果视图
     */
    public MediaUploadResult uploadLocalVideoFile(Path mp4File, String fileName, MediaUploadContext context) {
        if (mp4File == null || !Files.isRegularFile(mp4File)) {
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "合成视频文件不存在");
        }
        MediaUploadContext ctx = safeContext(context);
        String safeCategory = normalizeCategory(ctx.category(), ctx.allowedCategories());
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
        String safeName = MediaFormatUtils.normalizeFileName(fileName, mimeType);

        CustomStorageConfig customStorage = resolveCustomStorage(ctx.userId());
        if (customStorage != null) {
            String objectKey = buildObjectKey(customStorage.pathPrefix(), ctx, safeCategory, mimeType);
            if ("s3".equals(customStorage.mode())) {
                try (InputStream in = Files.newInputStream(mp4File)) {
                    return uploadStreamToCustomS3(customStorage, in, size, objectKey, mimeType, "video", safeCategory, safeName, null, null);
                } catch (BizException e) {
                    throw e;
                } catch (Exception e) {
                    throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "自定义 S3 上传成片失败: " + e.getMessage());
                }
            }
            if ("qiniu".equals(customStorage.mode())) {
                try {
                    return uploadBytesToQiniu(customStorage, Files.readAllBytes(mp4File), objectKey, mimeType, "video", safeCategory, safeName, null, null);
                } catch (BizException e) {
                    throw e;
                } catch (Exception e) {
                    throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "自定义七牛云上传成片失败: " + e.getMessage());
                }
            }
        }

        if (objectStorageService == null) {
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "当前节点未启用 MinIO 对象存储，请配置个人七牛云/S3 存储或开启服务端 MinIO");
        }
        String objectKey = buildObjectKey(ctx.namespace(), ctx, safeCategory, mimeType);
        long start = System.currentTimeMillis();
        try (InputStream in = Files.newInputStream(mp4File)) {
            String url = objectStorageService.upload(resolvePublicBucket(), in, objectKey, mimeType, size);
            log.info("本地合成视频上传 MinIO 成功, namespace={}, userId={}, scopeId={}, sizeBytes={}, costMs={}, key={}",
                    ctx.namespace(), ctx.userId(), ctx.scopeId(), size, System.currentTimeMillis() - start, objectKey);
            return buildResult(url, objectKey, "video", safeCategory, mimeType, safeName, size, null, null, "minio");
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("本地合成视频上传 MinIO 失败, namespace={}, userId={}, scopeId={}, sizeBytes={}",
                    ctx.namespace(), ctx.userId(), ctx.scopeId(), size, e);
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "成片上传对象存储失败，请稍后重试");
        }
    }

    /**
     * 处理 Base64 或 DataURI 编码的图片/短视频上传（供 MCP 工具与 Agent 直接调用）
     *
     * @param base64OrDataUri Base64 字符串或 {@code data:mime;base64,...}
     * @param fileName        可选原始文件名
     * @param declaredMime    可选显式声明的 MIME 类型
     * @param context         上传业务上下文
     * @return 上传结果视图
     */
    public MediaUploadResult uploadBase64(String base64OrDataUri,
                                          String fileName,
                                          String declaredMime,
                                          MediaUploadContext context) {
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

        long maxBase64 = Math.max(1024 * 1024L, properties.getMaxBase64Bytes());
        String cleaned = payload.replaceAll("\\s+", "");
        long estimatedBytes = (cleaned.length() * 3L) / 4L;
        if (estimatedBytes > maxBase64 + 1024) {
            throw new BizException(HttpStatus.BAD_REQUEST,
                    "Base64 载荷超过 " + (maxBase64 / (1024 * 1024)) + "MB 上限，大视频请改用 Multipart 流式上传接口");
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
        if (bytes.length > maxBase64) {
            throw new BizException(HttpStatus.BAD_REQUEST,
                    "Base64 载荷超过 " + (maxBase64 / (1024 * 1024)) + "MB 上限，请改用 Multipart 接口上传");
        }

        String hintMime = StringUtils.hasText(dataUriMime) ? dataUriMime : declaredMime;
        return uploadBytes(bytes, fileName, hintMime, context);
    }

    /**
     * 拉取外部公网 HTTP(S) 图片或视频并永久转存至对象存储（防止第三方生图/生视频临时链接过期失效）
     *
     * @param externalUrl 外部公网 URL（http/https）
     * @param context     上传业务上下文
     * @return 转存后的上传结果视图
     */
    public MediaUploadResult persistRemoteUrl(String externalUrl, MediaUploadContext context) {
        if (!StringUtils.hasText(externalUrl)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "远端媒体 URL 不能为空");
        }
        MediaUploadContext ctx = safeContext(context);
        String trimmed = externalUrl.trim();
        MediaFormatUtils.validatePublicHttpUrl(trimmed);

        long maxImage = Math.max(1024 * 1024L, properties.getMaxImageBytes());
        long maxVideo = Math.max(5L * 1024 * 1024, properties.getMaxVideoBytes());
        long limit = "image".equalsIgnoreCase(ctx.expectedKind()) ? maxImage : maxVideo;

        HttpGet get = new HttpGet(trimmed);
        get.setConfig(RequestConfig.custom()
                .setResponseTimeout(Timeout.ofSeconds(120))
                .setConnectionRequestTimeout(Timeout.ofSeconds(15))
                .build());
        get.setHeader("User-Agent", "nebula-media-sdk/1.0");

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
                ByteArrayOutputStream out = new ByteArrayOutputStream(
                        contentLen > 0 && contentLen < 8_000_000 ? (int) contentLen : 65536);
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
            log.warn("下载远端媒体转存失败, namespace={}, err={}", ctx.namespace(), e.getMessage());
            throw new BizException(HttpStatus.BAD_REQUEST, "下载远端媒体超时或连接失败: " + e.getMessage());
        }

        if (downloaded.bytes().length == 0) {
            throw new BizException(HttpStatus.BAD_REQUEST, "下载到的远端媒体内容为空");
        }
        String pathFileName = MediaFormatUtils.extractFileNameFromUrl(trimmed);
        log.info("远端媒体拉取完成准备转存, namespace={}, userId={}, scopeId={}, sizeBytes={}, fetchMs={}",
                ctx.namespace(), ctx.userId(), ctx.scopeId(), downloaded.bytes().length, System.currentTimeMillis() - start);
        return uploadBytes(downloaded.bytes(), pathFileName, downloaded.contentType(), ctx);
    }

    /**
     * 将校验通过的字节数组写入对象存储（未启用对象存储时对小图降级为内联 DataURI）
     *
     * @param bytes     媒体字节
     * @param mimeType  MIME 类型
     * @param mediaKind 媒体大类
     * @param origName  原始文件名
     * @param ctx       业务上下文
     * @param category  规范化分类
     * @param width     图片像素宽
     * @param height    图片像素高
     * @return 上传结果视图
     */
    private MediaUploadResult storeBytes(byte[] bytes,
                                         String mimeType,
                                         String mediaKind,
                                         String origName,
                                         MediaUploadContext ctx,
                                         String category,
                                         Integer width,
                                         Integer height) {
        String fileName = MediaFormatUtils.normalizeFileName(origName, mimeType);
        CustomStorageConfig customStorage = resolveCustomStorage(ctx.userId());
        if (customStorage != null) {
            String objectKey = buildObjectKey(customStorage.pathPrefix(), ctx, category, mimeType);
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
            String objectKey = buildObjectKey(ctx.namespace(), ctx, category, mimeType);
            long start = System.currentTimeMillis();
            try (ByteArrayInputStream in = new ByteArrayInputStream(bytes)) {
                String url = objectStorageService.upload(resolvePublicBucket(), in, objectKey, mimeType, bytes.length);
                log.info("媒体上传 MinIO 成功, namespace={}, userId={}, scopeId={}, kind={}, sizeBytes={}, costMs={}, key={}",
                        ctx.namespace(), ctx.userId(), ctx.scopeId(), mediaKind, bytes.length, System.currentTimeMillis() - start, objectKey);
                return buildResult(url, objectKey, mediaKind, category, mimeType, fileName, bytes.length, width, height, "minio");
            } catch (Exception e) {
                log.error("媒体上传 MinIO 失败, namespace={}, userId={}, scopeId={}, kind={}, sizeBytes={}",
                        ctx.namespace(), ctx.userId(), ctx.scopeId(), mediaKind, bytes.length, e);
                throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "媒体写入对象存储失败，请稍后重试");
            }
        }

        long maxInline = Math.max(512 * 1024L, properties.getMaxInlineImageBytes());
        if ("image".equals(mediaKind) && bytes.length <= maxInline) {
            String dataUri = "data:" + mimeType + ";base64," + Base64.getEncoder().encodeToString(bytes);
            log.info("对象存储未启用，图片降级返回内联 DataURI, namespace={}, userId={}, scopeId={}, sizeBytes={}",
                    ctx.namespace(), ctx.userId(), ctx.scopeId(), bytes.length);
            return buildResult(dataUri, null, mediaKind, category, mimeType, fileName, bytes.length, width, height, "inline_data_uri");
        }
        throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR,
                "当前节点未启用 MinIO 对象存储，无法持久化该" + ("video".equals(mediaKind) ? "视频" : "大尺寸图片") + "文件");
    }

    /**
     * 使用用户自定义 S3 兼容存储流式上传
     *
     * @param cfg       自定义存储配置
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
    private MediaUploadResult uploadStreamToCustomS3(CustomStorageConfig cfg,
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
        String ep = MediaFormatUtils.trimTrailingSlash(cfg.endpoint());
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
                    ? MediaFormatUtils.trimTrailingSlash(cfg.publicDomain())
                    : ep + "/" + cfg.bucket();
            String url = baseDomain + "/" + objectKey;
            log.info("媒体上传至用户自定义 S3 成功, bucket={}, kind={}, sizeBytes={}, costMs={}, key={}",
                    cfg.bucket(), mediaKind, size, System.currentTimeMillis() - start, objectKey);
            return buildResult(url, objectKey, mediaKind, category, mimeType, fileName, size, width, height, "s3");
        } catch (Exception e) {
            log.error("媒体上传至用户自定义 S3 失败, bucket={}, kind={}, sizeBytes={}",
                    cfg.bucket(), mediaKind, size, e);
            throw new BizException(HttpStatus.INTERNAL_SERVER_ERROR, "写入自定义 S3 存储失败: " + e.getMessage());
        }
    }

    /**
     * 使用纯 JDK HMAC-SHA1 PutPolicy 签名上传至用户自定义七牛云 Kodo 空间
     *
     * @param cfg       自定义七牛云配置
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
    private MediaUploadResult uploadBytesToQiniu(CustomStorageConfig cfg,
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
                ? MediaFormatUtils.trimTrailingSlash(cfg.endpoint())
                : MediaFormatUtils.QINIU_REGION_UPLOAD_HOSTS.getOrDefault(cfg.region(), "https://up-z0.qiniup.com");
        String uploadToken = MediaFormatUtils.buildQiniuUploadToken(cfg.accessKey(), cfg.secretKey(), cfg.bucket(), objectKey);
        String boundary = "----NebulaMediaQiniu" + UUID.randomUUID().toString().replace("-", "");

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

        String publicUrl = MediaFormatUtils.trimTrailingSlash(cfg.publicDomain()) + "/" + objectKey;
        log.info("媒体上传至用户自定义七牛云成功, bucket={}, kind={}, sizeBytes={}, costMs={}, key={}",
                cfg.bucket(), mediaKind, bytes.length, System.currentTimeMillis() - start, objectKey);
        return buildResult(publicUrl, objectKey, mediaKind, category, mimeType, fileName, bytes.length, width, height, "qiniu");
    }

    /**
     * 按前缀/用户/作用域/分类/日期生成对象存储路径
     *
     * @param prefix   路径前缀
     * @param ctx      上传上下文
     * @param category 规范化分类
     * @param mimeType MIME 类型
     * @return 对象路径
     */
    private String buildObjectKey(String prefix, MediaUploadContext ctx, String category, String mimeType) {
        String ext = MediaFormatUtils.extensionOf(mimeType);
        String fallbackNs = StringUtils.hasText(properties.getDefaultNamespace())
                ? properties.getDefaultNamespace().trim()
                : "media";
        String safePrefix = StringUtils.hasText(prefix)
                ? prefix.trim().replaceAll("^/+|/+$", "")
                : fallbackNs;
        if (!StringUtils.hasText(safePrefix)) {
            safePrefix = fallbackNs;
        }
        String scopeSeg = ctx.scopeId() != null ? String.valueOf(ctx.scopeId()) : "shared";
        String userSeg = ctx.userId() != null ? String.valueOf(ctx.userId()) : "anon";
        String day = LocalDate.now().format(DATE_FMT);
        String uid = UUID.randomUUID().toString().replace("-", "");
        return safePrefix + "/" + userSeg + "/" + scopeSeg + "/" + category + "/" + day + "/" + uid + "." + ext;
    }

    /**
     * 解析用户自定义对象存储配置
     *
     * @param userId 用户ID
     * @return 自定义配置或 null
     */
    private CustomStorageConfig resolveCustomStorage(Long userId) {
        if (customStorageResolver == null || userId == null) {
            return null;
        }
        return customStorageResolver.resolve(userId);
    }

    /**
     * 规范化上传上下文，填充默认命名空间
     *
     * @param raw 原始上下文
     * @return 安全上下文
     */
    private MediaUploadContext safeContext(MediaUploadContext raw) {
        String defaultNs = StringUtils.hasText(properties.getDefaultNamespace())
                ? properties.getDefaultNamespace().trim()
                : "media";
        if (raw == null) {
            return new MediaUploadContext(defaultNs, null, null, "storyboard", null, null);
        }
        String ns = StringUtils.hasText(raw.namespace()) ? raw.namespace().trim() : defaultNs;
        return new MediaUploadContext(ns, raw.userId(), raw.scopeId(), raw.category(), raw.expectedKind(), raw.allowedCategories());
    }

    /**
     * 校验实际识别的媒体大类是否满足期望类型
     *
     * @param expectedKind 期望大类（可空）
     * @param actualKind   实际大类
     * @param mimeType     实际 MIME
     */
    private static void enforceExpectedKind(String expectedKind, String actualKind, String mimeType) {
        if (StringUtils.hasText(expectedKind) && !expectedKind.equalsIgnoreCase(actualKind)) {
            throw new BizException(HttpStatus.BAD_REQUEST,
                    "媒体类型不匹配：期望 " + expectedKind + "，实际识别为 " + mimeType);
        }
    }

    /**
     * 按媒体大类校验文件体积上限
     *
     * @param mediaKind 媒体大类
     * @param sizeBytes 字节大小
     */
    private void enforceSizeLimit(String mediaKind, long sizeBytes) {
        long limit = "image".equals(mediaKind)
                ? Math.max(1024 * 1024L, properties.getMaxImageBytes())
                : Math.max(5L * 1024 * 1024, properties.getMaxVideoBytes());
        if (sizeBytes > limit) {
            throw new BizException(HttpStatus.BAD_REQUEST,
                    ("image".equals(mediaKind) ? "图片" : "视频") + "体积超过上限（最大 " + (limit / (1024 * 1024)) + "MB）");
        }
    }

    /**
     * 规范化业务分类
     *
     * @param category          原始分类
     * @param allowedCategories 自定义白名单（可为空，回退全局默认白名单）
     * @return 合法分类编码
     */
    private String normalizeCategory(String category, Set<String> allowedCategories) {
        Set<String> whitelist = (allowedCategories != null && !allowedCategories.isEmpty())
                ? allowedCategories
                : properties.getAllowedCategories();
        if (!StringUtils.hasText(category)) {
            return "storyboard";
        }
        String norm = category.trim().toLowerCase(Locale.ROOT);
        return (whitelist != null && whitelist.contains(norm)) ? norm : "storyboard";
    }

    /**
     * 获取生效的公开存储桶名称
     *
     * @return 桶名
     */
    private String resolvePublicBucket() {
        return StringUtils.hasText(properties.getPublicBucket()) ? properties.getPublicBucket().trim() : "public";
    }

    /**
     * 组装统一上传结果对象
     *
     * @param url         访问 URL
     * @param objectKey   对象键
     * @param mediaKind   媒体大类
     * @param category    业务分类
     * @param contentType MIME 类型
     * @param fileName    文件名
     * @param sizeBytes   字节数
     * @param width       图片像素宽
     * @param height      图片像素高
     * @param storage     存储方式
     * @return 上传结果视图
     */
    private static MediaUploadResult buildResult(String url,
                                                 String objectKey,
                                                 String mediaKind,
                                                 String category,
                                                 String contentType,
                                                 String fileName,
                                                 long sizeBytes,
                                                 Integer width,
                                                 Integer height,
                                                 String storage) {
        MediaUploadResult result = new MediaUploadResult();
        result.setUrl(url);
        result.setObjectKey(objectKey);
        result.setMediaKind(mediaKind);
        result.setCategory(category);
        result.setContentType(contentType);
        result.setFileName(fileName);
        result.setSizeBytes(sizeBytes);
        result.setWidth(width);
        result.setHeight(height);
        result.setStorage(storage);
        return result;
    }

    /**
     * 写入单个 multipart 表单文本字段
     *
     * @param out      输出缓冲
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
     * 可抛出 IOException 的输入流提供器接口
     * 1. 解耦 SDK 与 Spring Web MultipartFile，支持任意流式数据源按需多次打开（魔数探测 + 正式落盘）
     *
     * @date: 2026-12-31 09:56:00
     * @author xiangqian
     */
    @FunctionalInterface
    public interface CheckedInputStreamSupplier {

        /**
         * 打开一个新的媒体输入流
         *
         * @return 输入流实例
         * @throws IOException 打开流失败时抛出
         */
        InputStream openStream() throws IOException;
    }

    /**
     * 内部远端媒体下载结果载体
     * 1. 打包远端响应的二进制字节与 Content-Type 头
     *
     * @param bytes       媒体二进制字节
     * @param contentType 上游响应 Content-Type
     * @date: 2026-12-31 09:56:00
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
