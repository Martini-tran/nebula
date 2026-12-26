package com.nebula.scribe.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 作品级短剧发行总配置响应视图
 * 1. 与前端 {@code WorkDistributionConfig} 类型字段一一对应
 * 2. 尚未持久化配置时由服务层填充默认平台矩阵与免费试看集数
 *
 * @date: 2026-12-26 17:35:00
 * @author xiangqian
 */
@Data
public class WorkDistributionConfigVO {

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 已启用的发行平台列表
     */
    private List<String> enabledPlatforms;

    /**
     * 商业化变现模式
     */
    private String monetizationModel;

    /**
     * 前 N 集免费试看上限
     */
    private Integer freeEpisodeLimit;

    /**
     * 微短剧备案号或上线登记号
     */
    private String filingNumber;

    /**
     * 宣发一句话核心卖点
     */
    private String promoTagline;

    /**
     * 默认通用话题标签列表
     */
    private List<String> defaultHashtags;

    /**
     * 计划全剧总集数
     */
    private Integer plannedTotalEpisodes;

    /**
     * 最近更新时间
     */
    private LocalDateTime updateTime;
}
