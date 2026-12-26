package com.nebula.scribe.vo;

import com.nebula.scribe.dto.EpisodePlatformReleaseDTO;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 单集制片进度与多平台发行记录响应视图
 * 1. 与前端 {@code EpisodeDistributionMeta} 字段一一对应，按 {@code episodeId} 关联分镜集
 * 2. 包含制片阶段、解锁策略、9:16 竖版封面信息与各平台发布复盘明细
 *
 * @date: 2026-12-26 17:35:00
 * @author xiangqian
 */
@Data
public class EpisodeDistributionVO {

    /**
     * 关联分镜集ID（字符串序列化形式）
     */
    private String episodeId;

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 制片阶段编码
     */
    private String stage;

    /**
     * 商业化解锁策略编码
     */
    private String accessType;

    /**
     * 计划交付或上线日期（YYYY-MM-DD）
     */
    private String plannedReleaseDate;

    /**
     * 剧集 9:16 竖版封面图地址或 DataURI
     */
    private String coverUrl;

    /**
     * 封面主标题花字文案
     */
    private String coverTitle;

    /**
     * 制片负责人或备注
     */
    private String producerNote;

    /**
     * 各平台发布记录与复盘数据列表
     */
    private List<EpisodePlatformReleaseDTO> releases;

    /**
     * 最近更新时间
     */
    private LocalDateTime updateTime;
}
