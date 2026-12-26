package com.nebula.scribe.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 局部更新短剧分镜集请求体
 * 1. 所有字段均为可选，未传入时保持原值不变
 * 2. 支持更新单集元数据、改编来源章节、关联时间线事件与三段骨架
 *
 * @date: 2026-12-26 17:35:00
 * @author xiangqian
 */
@Data
public class StoryboardEpisodeUpdateRequest {

    /**
     * 剧集编号（第 N 集）
     */
    @Min(value = 1, message = "剧集编号不能小于 1")
    @Max(value = 9999, message = "剧集编号不能超过 9999")
    private Integer episodeNo;

    /**
     * 单集标题
     */
    @Size(max = 120, message = "单集标题不能超过 120 字")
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
     * 目标画幅
     */
    @Size(max = 16, message = "目标画幅长度不合法")
    private String aspectRatio;

    /**
     * 目标集长（单位：秒）
     */
    @Min(value = 10, message = "目标集长不能小于 10 秒")
    @Max(value = 1800, message = "目标集长不能超过 1800 秒")
    private Integer targetDurationSec;

    /**
     * 开篇黄金钩子
     */
    @Size(max = 500, message = "开篇钩子不能超过 500 字")
    private String hook;

    /**
     * 本集核心爆点
     */
    @Size(max = 500, message = "本集爆点不能超过 500 字")
    private String climax;

    /**
     * 集尾悬念卡点
     */
    @Size(max = 500, message = "集尾卡点不能超过 500 字")
    private String cliffhanger;
}
