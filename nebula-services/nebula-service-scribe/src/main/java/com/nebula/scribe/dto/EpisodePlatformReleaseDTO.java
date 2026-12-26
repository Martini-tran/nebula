package com.nebula.scribe.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 单集在单平台的发布状态与复盘数据条目
 * 1. 记录单平台审核状态、平台定制标题、话题标签、定时发布时间与上线链接
 * 2. 记录审核意见及上线后的播放量与完播率复盘指标
 *
 * @date: 2026-12-26 17:35:00
 * @author xiangqian
 */
@Data
public class EpisodePlatformReleaseDTO {

    /**
     * 发行平台编码：hongguo/douyin/wechat_channels/kuaishou/bilibili/overseas
     */
    private String platform;

    /**
     * 平台发布状态编码：unscheduled/reviewing/scheduled/published/rejected
     */
    private String status;

    /**
     * 该平台适配的吸睛标题（留空则沿用剧集标题）
     */
    private String customTitle;

    /**
     * 该平台话题标签列表
     */
    private List<String> hashtags;

    /**
     * 计划或实际发布时间（格式：YYYY-MM-DD HH:mm）
     */
    private String publishAt;

    /**
     * 已发布线上链接或平台剧集ID
     */
    private String publishUrl;

    /**
     * 平台审核意见、驳回原因或投流备注
     */
    private String reviewNote;

    /**
     * 复盘数据：累计播放量
     */
    private Long views;

    /**
     * 复盘数据：完播率（百分比，如 64.5 表示 64.5%）
     */
    private BigDecimal completionRate;

    /**
     * 记录更新时间字符串
     */
    private String updateTime;
}
