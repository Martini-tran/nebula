package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 保存单集制片进度与多平台发行元数据请求体
 * 1. 更新单集所处制片阶段、付费解锁策略、排期日期与 9:16 封面文案
 * 2. 整体同步单集在各启用平台的发布状态、定制标题与复盘指标
 *
 * @date: 2026-12-26 17:35:00
 * @author xiangqian
 */
@Data
public class EpisodeDistributionSaveRequest {

    /**
     * 制片阶段：planning/storyboarding/producing/editing/ready/published
     */
    @NotBlank(message = "制片阶段不能为空")
    private String stage;

    /**
     * 商业化解锁策略：free/ad_unlock/paid
     */
    @NotBlank(message = "商业化解锁策略不能为空")
    private String accessType;

    /**
     * 计划交付或上线日期（YYYY-MM-DD）
     */
    @Size(max = 32, message = "计划上线日期格式过长")
    private String plannedReleaseDate;

    /**
     * 剧集 9:16 竖版封面图 URL 或 DataURI
     */
    private String coverUrl;

    /**
     * 封面主标题花字文案
     */
    @Size(max = 120, message = "封面花字文案不能超过 120 字")
    private String coverTitle;

    /**
     * 制片负责人或备注
     */
    @Size(max = 500, message = "制片备注不能超过 500 字")
    private String producerNote;

    /**
     * 各平台发布状态与复盘记录列表
     */
    @NotNull(message = "平台发布记录列表不能为空")
    private List<EpisodePlatformReleaseDTO> releases;
}
