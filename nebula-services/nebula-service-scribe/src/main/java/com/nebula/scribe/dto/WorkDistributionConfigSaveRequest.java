package com.nebula.scribe.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 保存作品级短剧发行总配置请求体
 * 1. 配置全剧启用的发行平台、商业化变现模式、免费试看集数与计划总集数
 * 2. 配置微短剧备案号、核心宣发卖点与默认话题标签
 *
 * @date: 2026-12-26 17:35:00
 * @author xiangqian
 */
@Data
public class WorkDistributionConfigSaveRequest {

    /**
     * 已启用的发行平台编码列表
     */
    @NotNull(message = "发行平台列表不能为空")
    private List<String> enabledPlatforms;

    /**
     * 变现模式：free_ad / freemium_paywall / platform_buyout
     */
    @NotBlank(message = "变现模式不能为空")
    private String monetizationModel;

    /**
     * 前 N 集免费试看上限
     */
    @NotNull(message = "免费试看集数不能为空")
    @Min(value = 0, message = "免费试看集数不能小于 0")
    @Max(value = 9999, message = "免费试看集数不能超过 9999")
    private Integer freeEpisodeLimit;

    /**
     * 微短剧备案号或上线登记号
     */
    @Size(max = 120, message = "备案号不能超过 120 字")
    private String filingNumber;

    /**
     * 宣发一句话核心卖点
     */
    @Size(max = 400, message = "核心卖点不能超过 400 字")
    private String promoTagline;

    /**
     * 默认通用话题标签列表
     */
    private List<String> defaultHashtags;

    /**
     * 计划全剧总集数
     */
    @NotNull(message = "计划总集数不能为空")
    @Min(value = 1, message = "计划总集数不能小于 1")
    @Max(value = 9999, message = "计划总集数不能超过 9999")
    private Integer plannedTotalEpisodes;
}
