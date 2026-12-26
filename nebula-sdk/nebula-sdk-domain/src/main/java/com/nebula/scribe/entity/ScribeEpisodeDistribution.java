package com.nebula.scribe.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 写作台单集制片与多平台发行记录表实体（对应表 {@code scribe_episode_distribution}）
 * 1. 与分镜集按 {@code episodeId} 一对一绑定，记录单集制片阶段、付费属性与 9:16 竖版封面信息
 * 2. 存储各短剧平台的排期、审核意见、上线链接与复盘播放/完播率数据 JSON
 *
 * @date: 2026-12-26 17:30:00
 * @author xiangqian
 */
@Data
@TableName("scribe_episode_distribution")
public class ScribeEpisodeDistribution implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 剧集发行记录主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 关联分镜集ID（唯一约束，关联 scribe_storyboard_episode.id）
     */
    private Long episodeId;

    /**
     * 制片阶段取值：planning/storyboarding/producing/editing/ready/published
     */
    private String stage;

    /**
     * 商业化解锁策略取值：free/ad_unlock/paid
     */
    private String accessType;

    /**
     * 计划交付或上线日期（格式：YYYY-MM-DD）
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
     * 制片负责人或备注信息
     */
    private String producerNote;

    /**
     * 各平台发布记录与复盘数据，JSON 数组结构
     */
    private String releases;

    /**
     * 创建人ID
     */
    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /**
     * 更新人ID
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    /**
     * 更新时间
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /**
     * 逻辑删除标记：0未删除、1已删除
     */
    @TableLogic
    private Integer deleted;

    /**
     * 逻辑删除时间
     */
    private LocalDateTime deleteTime;
}
