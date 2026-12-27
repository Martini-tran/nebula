package com.nebula.scribe.dto;

import lombok.Data;

/**
 * 分镜集镜头汇总统计传输对象
 * 1. 承接按分镜集分组统计的镜头总数与累计时长，避免精简列表接口扫描大字段 {@code takes}
 *
 * @date: 2026-12-27 23:18:00
 * @author xiangqian
 */
@Data
public class EpisodeShotStatsDTO {

    /**
     * 分镜集ID
     */
    private Long episodeId;

    /**
     * 镜头总数
     */
    private Integer shotCount;

    /**
     * 累计总时长（单位：秒）
     */
    private Integer totalDurationSec;
}
