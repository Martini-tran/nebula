package com.nebula.scribe.controller;

import cn.dev33.satoken.apikey.annotation.SaCheckApiKey;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.domain.R;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.ShotTakeDTO;
import com.nebula.scribe.entity.ScribeCastingImage;
import com.nebula.scribe.entity.ScribeStoryboardShot;
import com.nebula.scribe.mapper.ScribeCastingImageMapper;
import com.nebula.scribe.mapper.ScribeStoryboardShotMapper;
import com.nebula.scribe.mcp.service.ScribeMcpPlotService;
import com.nebula.scribe.media.ScribeMediaSigner;
import com.nebula.scribe.media.ScribeMediaStorageService;
import com.nebula.scribe.service.ScribeWorkService;
import com.nebula.scribe.util.JsonLists;
import com.nebula.scribe.vo.ScribeMediaUploadVO;
import com.nebula.scribe.vo.StoryboardShotVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.type.TypeReference;

import java.time.Duration;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 写作台二进制媒体直出与流式上传控制器
 * 1. 按 HMAC-SHA256 签名直出定妆参考图与分镜抽卡首帧二进制流，避免列表 JSON 反复传输数 MB Base64 拖慢页面加载
 * 2. 提供同时支持网页登录态与 MCP {@code apikey} 鉴权的流式上传接口，支持图片与 100MB 以内视频直传 MinIO
 * 3. 提供单镜一步上传回写接口，便于前端与本地 AI 客户端一次完成大视频上传并绑定分镜 Take
 *
 * @date: 2026-12-27 00:24:00
 * @author xiangqian
 */
@Slf4j
@RestController
@RequestMapping("/media")
@RequiredArgsConstructor
public class ScribeMediaController {

    /**
     * 进程内定妆图片二进制缓存最大条目数（防大内存占用）
     */
    private static final int MAX_CACHE_ENTRIES = 64;

    /**
     * 进程内分镜抽卡首帧二进制缓存最大条目数（防大内存占用）
     */
    private static final int MAX_SHOT_TAKE_CACHE_ENTRIES = 96;

    /**
     * 抽卡版本池数组反序列化类型引用
     */
    private static final TypeReference<List<ShotTakeDTO>> TAKE_LIST = new TypeReference<>() {
    };

    /**
     * 定妆参考图数据访问接口
     */
    private final ScribeCastingImageMapper castingImageMapper;

    /**
     * 分镜镜头数据访问接口（用于按签名直出抽卡池内 DataURI 首帧）
     */
    private final ScribeStoryboardShotMapper shotMapper;

    /**
     * 媒体直链签名校验工具
     */
    private final ScribeMediaSigner mediaSigner;

    /**
     * MinIO 图片与视频媒体存储服务
     */
    private final ScribeMediaStorageService mediaStorageService;

    /**
     * 作品归属校验服务
     */
    private final ScribeWorkService workService;

    /**
     * 分镜单镜 Take 精准回写服务
     */
    private final ScribeMcpPlotService plotService;

    /**
     * 有界线程安全 LRU 缓存（key 为 imageId）
     */
    private final Map<Long, CachedBinary> cache = Collections.synchronizedMap(
            new LinkedHashMap<>(MAX_CACHE_ENTRIES + 1, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Long, CachedBinary> eldest) {
                    return size() > MAX_CACHE_ENTRIES;
                }
            });

    /**
     * 分镜抽卡首帧有界线程安全 LRU 缓存（key 为 shotId:takeId）
     */
    private final Map<String, CachedBinary> shotTakeCache = Collections.synchronizedMap(
            new LinkedHashMap<>(MAX_SHOT_TAKE_CACHE_ENTRIES + 1, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, CachedBinary> eldest) {
                    return size() > MAX_SHOT_TAKE_CACHE_ENTRIES;
                }
            });

    /**
     * 按签名直出单张定妆参考图二进制内容
     *
     * @param imageId 参考图ID
     * @param sig     HMAC-SHA256 签名
     * @return 二进制图片响应或 403/404
     */
    @GetMapping("/casting/{imageId}")
    public ResponseEntity<byte[]> getCastingImage(@PathVariable Long imageId,
                                                  @RequestParam(value = "sig", required = false) String sig) {
        if (!mediaSigner.verifyCastingImage(imageId, sig)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        CachedBinary cached = cache.get(imageId);
        if (cached == null) {
            ScribeCastingImage entity = castingImageMapper.selectById(imageId);
            if (entity == null || !StringUtils.hasText(entity.getUrl())) {
                return ResponseEntity.notFound().build();
            }
            cached = decodeDataUri(entity.getUrl());
            if (cached == null) {
                return ResponseEntity.notFound().build();
            }
            cache.put(imageId, cached);
        }

        return ResponseEntity.ok()
                .contentType(cached.mediaType())
                .cacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePrivate().immutable())
                .eTag("\"casting-" + imageId + "-" + cached.bytes().length + "\"")
                .body(cached.bytes());
    }

    /**
     * 按签名直出单条分镜抽卡首帧二进制内容，避免分镜列表 JSON 反复传输 MB 级 Base64
     *
     * @param shotId 镜头主键ID
     * @param takeId 抽卡版本ID
     * @param sig    HMAC-SHA256 签名
     * @return 二进制图片响应或 403/404
     */
    @GetMapping("/storyboard/{shotId}")
    public ResponseEntity<byte[]> getStoryboardTakeImage(
            @PathVariable Long shotId,
            @RequestParam(value = "takeId", required = false) String takeId,
            @RequestParam(value = "sig", required = false) String sig) {
        if (!mediaSigner.verifyShotTake(shotId, takeId, sig)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        String cleanTakeId = takeId.trim();
        String cacheKey = shotId + ":" + cleanTakeId;
        CachedBinary cached = shotTakeCache.get(cacheKey);
        if (cached == null) {
            ScribeStoryboardShot shot = shotMapper.selectById(shotId);
            if (shot == null || !StringUtils.hasText(shot.getTakes())) {
                return ResponseEntity.notFound().build();
            }
            List<ShotTakeDTO> takes = JsonLists.readObjects(shot.getTakes(), TAKE_LIST);
            String matchedUrl = takes.stream()
                    .filter(t -> cleanTakeId.equals(t.getId()) && StringUtils.hasText(t.getImageUrl()))
                    .map(ShotTakeDTO::getImageUrl)
                    .findFirst()
                    .orElse(null);
            if (!StringUtils.hasText(matchedUrl)) {
                return ResponseEntity.notFound().build();
            }
            cached = decodeDataUri(matchedUrl);
            if (cached == null) {
                return ResponseEntity.notFound().build();
            }
            shotTakeCache.put(cacheKey, cached);
        }

        return ResponseEntity.ok()
                .contentType(cached.mediaType())
                .cacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePrivate().immutable())
                .eTag("\"sb-" + shotId + "-" + Integer.toHexString(cleanTakeId.hashCode()) + "-" + cached.bytes().length + "\"")
                .body(cached.bytes());
    }

    /**
     * 上传单张图片或单个视频到对象存储并返回永久直链（同时支持登录态与 MCP {@code apikey}）
     *
     * @param file     媒体文件（支持 JPEG/PNG/WebP/GIF 与 MP4/WebM/MOV）
     * @param workId   可选归属作品ID（传入时校验作者归属）
     * @param category 业务分类（storyboard/video/casting/cover，默认 storyboard）
     * @return 媒体上传结果
     */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @SaCheckApiKey
    public R<ScribeMediaUploadVO> uploadMedia(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "workId", required = false) Long workId,
            @RequestParam(value = "category", required = false) String category) {
        Long userId = requireUserId();
        if (workId != null) {
            workService.detail(workId);
        }
        return R.success(mediaStorageService.uploadMultipart(file, userId, workId, category));
    }

    /**
     * 一步上传分镜首帧图或生成视频并自动追加为目标镜头的 Take（同时支持登录态与 MCP {@code apikey}）
     *
     * @param workId     作品ID
     * @param episodeId  分镜集ID
     * @param shotId     镜头ID
     * @param file       主素材文件（图片或 MP4/WebM/MOV 视频）
     * @param poster     可选视频封面图文件（上传视频时可一并附带；不传时自动复用镜头现有首帧）
     * @param label      可选版本名称
     * @param kind       可选素材类型（keyframe/video，留空按上传文件自动识别）
     * @param model      可选生成模型名
     * @param seed       可选随机种子
     * @param note       可选抽卡备注
     * @param select     是否设为当前选定入片版本（默认 true）
     * @param nextStatus 可选显式指定镜头推进状态
     * @return 包含媒体上传元信息与更新后镜头视图的响应
     */
    @PostMapping(value = "/works/{workId}/episodes/{episodeId}/shots/{shotId}/takes/upload",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @SaCheckApiKey
    public R<Map<String, Object>> uploadShotTakeMedia(
            @PathVariable Long workId,
            @PathVariable Long episodeId,
            @PathVariable Long shotId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "poster", required = false) MultipartFile poster,
            @RequestParam(value = "label", required = false) String label,
            @RequestParam(value = "kind", required = false) String kind,
            @RequestParam(value = "model", required = false) String model,
            @RequestParam(value = "seed", required = false) String seed,
            @RequestParam(value = "note", required = false) String note,
            @RequestParam(value = "select", defaultValue = "true") boolean select,
            @RequestParam(value = "nextStatus", required = false) String nextStatus) {
        Long userId = requireUserId();
        workService.detail(workId);

        String cleanKind = StringUtils.hasText(kind) ? kind.trim() : null;
        boolean is3dOrVideoSlot = "video".equalsIgnoreCase(cleanKind)
                || "previs_video".equalsIgnoreCase(cleanKind)
                || "depth_video".equalsIgnoreCase(cleanKind)
                || "pose_video".equalsIgnoreCase(cleanKind);
        String targetCategory = is3dOrVideoSlot ? "video"
                : ("depth_frame0".equalsIgnoreCase(cleanKind) ? "studio3d" : "storyboard");
        ScribeMediaUploadVO uploaded = mediaStorageService.uploadMultipart(file, userId, workId, targetCategory);

        ShotTakeDTO take = new ShotTakeDTO();
        take.setLabel(label);
        take.setModel(model);
        take.setSeed(seed);
        take.setNote(note);

        if ("video".equals(uploaded.getMediaKind())) {
            take.setKind(is3dOrVideoSlot ? cleanKind : "video");
            take.setVideoUrl(uploaded.getUrl());
            if (poster != null && !poster.isEmpty()) {
                ScribeMediaUploadVO posterVo = mediaStorageService.uploadMultipart(poster, userId, workId, "storyboard");
                if (!"image".equals(posterVo.getMediaKind())) {
                    throw new BizException(HttpStatus.BAD_REQUEST, "视频封面（poster）必须是图片格式");
                }
                take.setImageUrl(posterVo.getUrl());
            }
        } else {
            take.setKind(cleanKind != null ? cleanKind : "keyframe");
            take.setImageUrl(uploaded.getUrl());
        }

        StoryboardShotVO updatedShot = plotService.appendShotTake(
                workId, episodeId, shotId, take, select, nextStatus);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("media", uploaded);
        result.put("shot", updatedShot);
        return R.success(result);
    }

    /**
     * 校验当前请求已通过登录态或 API Key 完成认证并返回用户ID
     *
     * @return 当前用户ID
     */
    private static Long requireUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BizException(HttpStatus.UNAUTHORIZED, "未登录或 API Key 无效");
        }
        return userId;
    }

    /**
     * 解码 DataURI 为二进制字节与对应 MediaType
     *
     * @param rawUrl 数据库存储的图片地址
     * @return 解码结果；非 DataURI 或非法格式返回 null
     */
    private static CachedBinary decodeDataUri(String rawUrl) {
        String trimmed = rawUrl.trim();
        if (!trimmed.startsWith("data:")) {
            return null;
        }
        int comma = trimmed.indexOf(',');
        if (comma < 0) {
            return null;
        }
        String meta = trimmed.substring(5, comma);
        int semi = meta.indexOf(';');
        String mime = (semi >= 0 ? meta.substring(0, semi) : meta).trim();
        MediaType mediaType;
        try {
            mediaType = StringUtils.hasText(mime) ? MediaType.parseMediaType(mime) : MediaType.IMAGE_PNG;
        } catch (Exception e) {
            mediaType = MediaType.IMAGE_PNG;
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(trimmed.substring(comma + 1).replaceAll("\\s+", ""));
            if (bytes.length == 0) {
                return null;
            }
            return new CachedBinary(bytes, mediaType);
        } catch (IllegalArgumentException e) {
            log.warn("解码定妆图 DataURI 失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 缓存中的图片二进制条目
     * 1. 保存解码后的字节数组与 MIME 类型，避免每次请求重复 Base64 解码
     *
     * @param bytes     图片二进制内容
     * @param mediaType 响应 Content-Type
     * @date: 2026-12-27 00:24:00
     * @author xiangqian
     */
    private record CachedBinary(
            /**
             * 图片二进制内容
             */
            byte[] bytes,
            /**
             * 响应 Content-Type
             */
            MediaType mediaType
    ) {
    }
}
