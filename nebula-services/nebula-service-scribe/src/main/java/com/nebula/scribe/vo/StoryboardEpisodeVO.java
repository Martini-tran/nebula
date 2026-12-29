package com.nebula.scribe.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 短剧分镜集响应视图
 * 1. 与前端 {@code StoryboardEpisode} 字段严格对齐，主键以字符串形式返回
 * 2. 携带本集改编来源章节、推进时间线事件、短剧三段骨架及有序镜头列表
 *
 * @date: 2026-12-26 17:35:00
 * @author xiangqian
 */
@Data
public class StoryboardEpisodeVO {

    /**
     * 分镜集ID（字符串序列化形式）
     */
    private String id;

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 剧集编号（第 N 集）
     */
    private Integer episodeNo;

    /**
     * 单集标题
     */
    private String title;

    /**
     * 改编来源小说章节ID列表
     */
    private List<Long> chapterIds;

    /**
     * 本集推进的时间线剧情事件ID列表
     */
    private List<Long> timelineEventIds;

    /**
     * 目标短剧画幅
     */
    private String aspectRatio;

    /**
     * 目标集长（单位：秒）
     */
    private Integer targetDurationSec;

    /**
     * 开篇黄金钩子
     */
    private String hook;

    /**
     * 本集核心爆点
     */
    private String climax;

    /**
     * 集尾悬念卡点
     */
    private String cliffhanger;

    /**
     * FFmpeg 合成的整集成片 MP4 直链
     */
    private String finalVideoUrl;

    /**
     * 整集成片总时长（秒）
     */
    private Integer finalVideoDurationSec;

    /**
     * 整集成片最近合成时间
     */
    private LocalDateTime finalVideoUpdatedAt;

    /**
     * 本集有序分镜镜头列表
     */
    private List<StoryboardShotVO> shots;

    /**
     * 本集镜头总数（精简模式下未展开 shots 时仍可展示集卡片统计）
     */
    private Integer shotCount;

    /**
     * 本集累计总时长（单位：秒，精简模式下直接返回）
     */
    private Integer totalDurationSec;

    /**
     * 本集镜头明细是否已加载（false 表示精简摘要态，切换至本集时按需拉取）
     */
    private Boolean shotsLoaded;

    /**
     * 最近更新时间
     */
    private LocalDateTime updateTime;
}
