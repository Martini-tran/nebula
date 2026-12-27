package com.nebula.scribe.service.impl;

import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.ai.ScribeImageGateway;
import com.nebula.scribe.dto.ImageGenerateRequest;
import com.nebula.scribe.dto.ShotTakeDTO;
import com.nebula.scribe.entity.ScribeCastingImage;
import com.nebula.scribe.entity.ScribeStoryboardShot;
import com.nebula.scribe.mapper.ScribeCastingImageMapper;
import com.nebula.scribe.mapper.ScribeStoryboardShotMapper;
import com.nebula.scribe.media.ScribeMediaSigner;
import com.nebula.scribe.service.ScribeImageService;
import com.nebula.scribe.util.JsonLists;
import com.nebula.scribe.vo.ImageGenerateResultVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 写作台 AI 生图业务服务实现
 * 1. 统一把短剧画幅（9:16、16:9、3:4、1:1）映射为上游生图标准像素尺寸
 * 2. 组装正负向提示词并透传参考图至 {@link ScribeImageGateway}，输出标准化图片视图
 *
 * @date: 2026-12-26 19:02:00
 * @author xiangqian
 */
@Slf4j
@Service
public class ScribeImageServiceImpl implements ScribeImageService {

    /**
     * 抽卡版本池数组反序列化类型引用
     */
    private static final TypeReference<List<ShotTakeDTO>> TAKE_LIST = new TypeReference<>() {
    };

    /**
     * 常用短剧画幅到 OpenAI 兼容像素尺寸的映射表
     */
    private static final Map<String, String> ASPECT_RATIO_SIZE_MAP = Map.of(
            "9:16", "1024x1792",
            "16:9", "1792x1024",
            "3:4", "896x1152",
            "4:3", "1152x896",
            "1:1", "1024x1024"
    );

    /**
     * 底层 AI 生图网关
     */
    private final ScribeImageGateway imageGateway;

    /**
     * 定妆参考图数据访问接口（用于把站内签名直链还原为真实 DataURI 供图生图使用）
     */
    private final ScribeCastingImageMapper castingImageMapper;

    /**
     * 分镜镜头数据访问接口（用于把分镜抽卡首帧签名直链还原为真实 DataURI 供精修改图使用）
     */
    private final ScribeStoryboardShotMapper shotMapper;

    /**
     * 站内媒体签名解析器
     */
    private final ScribeMediaSigner mediaSigner;

    /**
     * 构造 AI 生图服务（Spring 自动装配入口）
     *
     * @param imageGateway       底层生图网关
     * @param castingImageMapper 定妆图 Mapper
     * @param shotMapper         分镜镜头 Mapper
     * @param mediaSigner        站内媒体签名器
     */
    @Autowired
    public ScribeImageServiceImpl(ScribeImageGateway imageGateway,
                                  ScribeCastingImageMapper castingImageMapper,
                                  ScribeStoryboardShotMapper shotMapper,
                                  ScribeMediaSigner mediaSigner) {
        this.imageGateway = imageGateway;
        this.castingImageMapper = castingImageMapper;
        this.shotMapper = shotMapper;
        this.mediaSigner = mediaSigner;
    }

    /**
     * 构造 AI 生图服务（兼容定妆单测重载）
     *
     * @param imageGateway       底层生图网关
     * @param castingImageMapper 定妆图 Mapper
     * @param mediaSigner        站内媒体签名器
     */
    public ScribeImageServiceImpl(ScribeImageGateway imageGateway,
                                  ScribeCastingImageMapper castingImageMapper,
                                  ScribeMediaSigner mediaSigner) {
        this(imageGateway, castingImageMapper, null, mediaSigner);
    }

    /**
     * 构造 AI 生图服务（兼容单测精简重载）
     *
     * @param imageGateway 底层生图网关
     */
    public ScribeImageServiceImpl(ScribeImageGateway imageGateway) {
        this(imageGateway, null, null, new ScribeMediaSigner());
    }

    /**
     * 查询站内 AI 生图服务就绪状态与能力元数据
     *
     * @return 状态映射
     */
    @Override
    public Map<String, Object> status() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("available", imageGateway.isAvailable());
        info.put("provider", imageGateway.provider());
        info.put("defaultSize", imageGateway.defaultSize());
        info.put("supportsReferenceEdit", true);
        return info;
    }

    /**
     * 执行一次 AI 生图请求
     *
     * @param req 生图请求参数
     * @return 生图结果视图
     */
    @Override
    public ImageGenerateResultVO generate(ImageGenerateRequest req) {
        if (req == null || !StringUtils.hasText(req.getPrompt())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "生图提示词不能为空");
        }
        String finalPrompt = buildFinalPrompt(req.getPrompt(), req.getNegativePrompt());
        String targetSize = resolveSize(req.getSize(), req.getAspectRatio());
        List<String> refs = req.getReferenceImages() == null
                ? Collections.emptyList()
                : req.getReferenceImages().stream()
                        .filter(StringUtils::hasText)
                        .map(String::trim)
                        .map(this::resolveInternalReferenceUrl)
                        .filter(StringUtils::hasText)
                        .limit(3)
                        .toList();

        ScribeImageGateway.GeneratedImage generated = imageGateway.generate(
                new ScribeImageGateway.ImageGenerationCommand(finalPrompt, targetSize, req.getModel(), refs));

        ImageGenerateResultVO vo = new ImageGenerateResultVO();
        vo.setUrl(generated.url());
        vo.setMimeType(generated.mimeType());
        vo.setWidth(generated.width());
        vo.setHeight(generated.height());
        vo.setSize(generated.size());
        vo.setMode(generated.mode());
        vo.setProvider(imageGateway.provider());
        vo.setModel(generated.model());
        vo.setRevisedPrompt(generated.revisedPrompt());
        vo.setCostMs(generated.costMs());
        vo.setCreateTime(LocalDateTime.now());
        return vo;
    }

    /**
     * 拼接正向提示词与可选负向排除约束
     *
     * @param prompt         正向提示词
     * @param negativePrompt 负向排除词
     * @return 最终提示词
     */
    private static String buildFinalPrompt(String prompt, String negativePrompt) {
        String cleanPrompt = prompt.trim();
        if (!StringUtils.hasText(negativePrompt)) {
            return cleanPrompt;
        }
        return cleanPrompt + "\n严格避免出现：" + negativePrompt.trim();
    }

    /**
     * 优先解析显式像素尺寸，否则按画幅比例映射，最后回退默认尺寸
     *
     * @param explicitSize 显式尺寸（如 1024x1792）
     * @param aspectRatio  画幅比例（如 9:16）
     * @return 规范化后的像素尺寸
     */
    private String resolveSize(String explicitSize, String aspectRatio) {
        if (StringUtils.hasText(explicitSize)) {
            String clean = explicitSize.trim();
            if (!clean.matches("\\d{3,4}x\\d{3,4}")) {
                throw new BizException(HttpStatus.BAD_REQUEST, "图片尺寸格式无效，应为 宽x高（如 1024x1792）");
            }
            return clean;
        }
        if (StringUtils.hasText(aspectRatio)) {
            String mapped = ASPECT_RATIO_SIZE_MAP.get(aspectRatio.trim());
            if (mapped != null) {
                return mapped;
            }
        }
        return imageGateway.defaultSize();
    }

    /**
     * 若参考图是站内定妆图或分镜抽卡首帧签名直链，则验签后从数据库还原为原始 DataURI 供上游图生图使用
     *
     * @param rawRef 前端或 MCP 传入的参考图地址
     * @return 解析后的可用地址或 DataURI
     */
    private String resolveInternalReferenceUrl(String rawRef) {
        if (mediaSigner == null) {
            return rawRef;
        }
        if (castingImageMapper != null) {
            Long imageId = mediaSigner.extractVerifiedCastingImageId(rawRef);
            if (imageId != null) {
                ScribeCastingImage entity = castingImageMapper.selectById(imageId);
                return (entity != null && StringUtils.hasText(entity.getUrl())) ? entity.getUrl() : rawRef;
            }
        }
        if (shotMapper != null) {
            ScribeMediaSigner.ShotTakeRef takeRef = mediaSigner.extractVerifiedShotTake(rawRef);
            if (takeRef != null) {
                ScribeStoryboardShot shot = shotMapper.selectById(takeRef.shotId());
                if (shot != null && StringUtils.hasText(shot.getTakes())) {
                    List<ShotTakeDTO> takes = JsonLists.readObjects(shot.getTakes(), TAKE_LIST);
                    for (ShotTakeDTO take : takes) {
                        if (takeRef.takeId().equals(take.getId()) && StringUtils.hasText(take.getImageUrl())) {
                            return take.getImageUrl();
                        }
                    }
                }
            }
        }
        return rawRef;
    }
}
