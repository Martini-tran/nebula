package com.nebula.scribe.media;

import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.common.media.storage.CustomStorageConfig;
import com.nebula.common.media.storage.CustomStorageConfigResolver;
import com.nebula.common.media.storage.MediaStorageProperties;
import com.nebula.common.media.storage.MediaStorageService;
import com.nebula.common.media.storage.MediaUploadContext;
import com.nebula.common.media.storage.MediaUploadResult;
import com.nebula.common.media.util.MediaFormatUtils;
import com.nebula.common.oss.api.ObjectStorageService;
import com.nebula.scribe.service.ScribeUserAiConfigService;
import com.nebula.scribe.service.ScribeUserAiConfigService.ResolvedStorageConfig;
import com.nebula.scribe.vo.ScribeMediaUploadVO;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 写作台图片与视频媒体存储服务
 * 1. 基于公共 {@link MediaStorageService} 承接 Multipart 上传、本地成片上传、Base64 上传与远端 URL 转存
 * 2. 绑定写作台命名空间（{@code scribe}）、业务分类白名单及作者级 BYOK 自定义对象存储解析
 *
 * @date: 2026-12-27 17:48:00
 * @author xiangqian
 */
@Service
public class ScribeMediaStorageService {

    /**
     * 写作台对象路径命名空间前缀
     */
    private static final String NAMESPACE = "scribe";

    /**
     * 写作台允许的业务分类白名单（含 3D 制片工坊渲染与深度预演素材）
     */
    private static final Set<String> ALLOWED_CATEGORIES = Set.of(
            "storyboard", "video", "casting", "cover", "studio3d");

    /**
     * 底层公共媒体存储引擎
     */
    private final MediaStorageService delegate;

    /**
     * 构造写作台媒体存储服务
     *
     * @param storageProvider    对象存储服务提供器
     * @param userConfigProvider 作者级动态配置服务提供器
     * @param publicBucket       公开桶名称
     * @param maxImageBytes      图片体积上限（字节）
     * @param maxVideoBytes      视频体积上限（字节）
     * @param maxBase64Bytes     Base64 载荷体积上限（字节）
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
                MediaStorageService.createDefaultHttpClient());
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
        MediaStorageProperties props = new MediaStorageProperties();
        props.setPublicBucket(StringUtils.hasText(publicBucket) ? publicBucket.trim() : "public");
        props.setDefaultNamespace(NAMESPACE);
        props.setMaxImageBytes(maxImageBytes);
        props.setMaxVideoBytes(maxVideoBytes);
        props.setMaxBase64Bytes(maxBase64Bytes);
        props.setAllowedCategories(new LinkedHashSet<>(ALLOWED_CATEGORIES));

        CustomStorageConfigResolver customResolver = userAiConfigService == null ? null : userId -> {
            ResolvedStorageConfig cfg = userAiConfigService.resolveCustomStorage(userId);
            if (cfg == null) {
                return null;
            }
            return new CustomStorageConfig(
                    cfg.mode(),
                    cfg.endpoint(),
                    cfg.region(),
                    cfg.bucket(),
                    cfg.accessKey(),
                    cfg.secretKey(),
                    cfg.publicDomain(),
                    cfg.pathPrefix()
            );
        };
        this.delegate = new MediaStorageService(objectStorageService, customResolver, props, httpClient);
    }

    /**
     * 判断当前作者是否拥有可用的对象存储（优先作者自定义七牛/S3，否则看系统默认 MinIO）
     *
     * @return true 表示可直传对象存储
     */
    public boolean isObjectStorageEnabled() {
        return delegate.isObjectStorageEnabled(UserContext.getUserId());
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
        MediaUploadContext ctx = new MediaUploadContext(
                NAMESPACE, userId, workId, category, null, ALLOWED_CATEGORIES);
        MediaUploadResult result = delegate.uploadStream(
                file::getInputStream, file.getSize(), file.getOriginalFilename(), file.getContentType(), ctx);
        return toScribeVo(result);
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
        MediaUploadContext ctx = new MediaUploadContext(
                NAMESPACE, userId, workId, category, "video", ALLOWED_CATEGORIES);
        return toScribeVo(delegate.uploadLocalVideoFile(mp4File, fileName, ctx));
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
        MediaUploadContext ctx = new MediaUploadContext(
                NAMESPACE, userId, workId, category, expectedKind, ALLOWED_CATEGORIES);
        return toScribeVo(delegate.uploadBase64(base64OrDataUri, fileName, declaredMime, ctx));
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
        MediaUploadContext ctx = new MediaUploadContext(
                NAMESPACE, userId, workId, category, expectedKind, ALLOWED_CATEGORIES);
        return toScribeVo(delegate.persistRemoteUrl(externalUrl, ctx));
    }

    /**
     * 生成七牛云 Kodo 标准上传凭证（委托公共工具类）
     *
     * @param accessKey AccessKey
     * @param secretKey SecretKey
     * @param bucket    空间名
     * @param key       目标对象键
     * @return 七牛上传 Token
     */
    static String buildQiniuUploadToken(String accessKey, String secretKey, String bucket, String key) {
        return MediaFormatUtils.buildQiniuUploadToken(accessKey, secretKey, bucket, key);
    }

    /**
     * 基于文件魔数优先识别真实图片/视频 MIME（委托公共工具类）
     *
     * @param header       文件头部字节
     * @param len          有效头部长度
     * @param declaredMime 声明的 Content-Type
     * @param fileName     文件名
     * @return 标准 MIME 类型
     */
    static String resolveMimeType(byte[] header, int len, String declaredMime, String fileName) {
        return MediaFormatUtils.resolveMimeType(header, len, declaredMime, fileName);
    }

    /**
     * 通过文件头部魔数探测图片或视频类型（委托公共工具类）
     *
     * @param b   头部字节数组
     * @param len 有效字节数
     * @return MIME 类型或 null
     */
    static String sniffMagicMime(byte[] b, int len) {
        return MediaFormatUtils.sniffMagicMime(b, len);
    }

    /**
     * 从 PNG 或 JPEG 字节头解析像素宽高（委托公共工具类）
     *
     * @param bytes 图片字节数组
     * @return [width, height] 或 null
     */
    static int[] detectImageDimensions(byte[] bytes) {
        return MediaFormatUtils.detectImageDimensions(bytes);
    }

    /**
     * 将公共媒体上传结果转换为写作台视图对象
     *
     * @param src 公共上传结果
     * @return 写作台媒体上传结果视图
     */
    private static ScribeMediaUploadVO toScribeVo(MediaUploadResult src) {
        ScribeMediaUploadVO vo = new ScribeMediaUploadVO();
        vo.setUrl(src.getUrl());
        vo.setObjectKey(src.getObjectKey());
        vo.setMediaKind(src.getMediaKind());
        vo.setCategory(src.getCategory());
        vo.setContentType(src.getContentType());
        vo.setFileName(src.getFileName());
        vo.setSizeBytes(src.getSizeBytes());
        vo.setWidth(src.getWidth());
        vo.setHeight(src.getHeight());
        vo.setStorage(src.getStorage());
        return vo;
    }
}
