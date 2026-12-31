package com.nebula.common.media.image;

import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.exception.BizException;
import org.springframework.util.StringUtils;

import java.util.Map;

/**
 * 视频画幅比例到标准生图像素尺寸的映射与提示词拼装工具
 * 1. 统一将 9:16、16:9、3:4、4:3、1:1 等短视频画幅转换为 OpenAI 兼容生图尺寸并校验显式尺寸格式
 * 2. 提供正负向提示词的标准拼接方法，供短剧与电商生图服务共享
 *
 * @date: 2026-12-31 09:56:00
 * @author xiangqian
 */
public final class AspectRatioSizeMapper {

    /**
     * 常用画幅比例到标准像素尺寸映射表
     */
    public static final Map<String, String> ASPECT_RATIO_SIZE_MAP = Map.of(
            "9:16", "1024x1792",
            "16:9", "1792x1024",
            "3:4", "896x1152",
            "4:3", "1152x896",
            "1:1", "1024x1024"
    );

    /**
     * 禁止实例化工具类
     */
    private AspectRatioSizeMapper() {
    }

    /**
     * 优先校验显式尺寸，否则按画幅比例映射，最后回退默认尺寸
     *
     * @param explicitSize 显式尺寸（如 1024x1792）
     * @param aspectRatio  画幅比例（如 9:16）
     * @param defaultSize  兜底默认尺寸
     * @return 规范化后的像素尺寸
     */
    public static String resolveSize(String explicitSize, String aspectRatio, String defaultSize) {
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
        return StringUtils.hasText(defaultSize) ? defaultSize.trim() : "1024x1792";
    }

    /**
     * 拼接正向提示词与可选负向排除约束
     *
     * @param prompt         正向提示词
     * @param negativePrompt 负向排除词（可为空）
     * @return 最终发往生图模型的完整提示词
     */
    public static String mergePrompt(String prompt, String negativePrompt) {
        String cleanPrompt = prompt.trim();
        if (!StringUtils.hasText(negativePrompt)) {
            return cleanPrompt;
        }
        return cleanPrompt + "\n严格避免出现：" + negativePrompt.trim();
    }
}
