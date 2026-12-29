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
 * 写作台短剧分镜集表实体（对应表 {@code scribe_storyboard_episode}）
 * 1. 记录单集短剧的集号、标题、改编来源章节与推进的时间线事件列表
 * 2. 记录目标画幅、目标集长及短剧三段骨架（开篇钩子、本集爆点、集尾卡点）
 *
 * @date: 2026-12-26 17:30:00
 * @author xiangqian
 */
@Data
@TableName("scribe_storyboard_episode")
public class ScribeStoryboardEpisode implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 分镜集主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 剧集编号（第 N 集，从 1 开始）
     */
    private Integer episodeNo;

    /**
     * 单集标题
     */
    private String title;

    /**
     * 改编来源章节ID列表，JSON Long 数组结构（如 {@code [101,102]}）
     */
    private String chapterIds;

    /**
     * 本集推进的时间线事件ID列表，JSON Long 数组结构（如 {@code [12,13]}）
     */
    private String timelineEventIds;

    /**
     * 目标短剧画幅取值：9:16、16:9、3:4、1:1
     */
    private String aspectRatio;

    /**
     * 目标集长（单位：秒），竖屏短剧常用 60~90 秒
     */
    private Integer targetDurationSec;

    /**
     * 短剧开篇黄金钩子描述
     */
    private String hook;

    /**
     * 本集核心爆点描述
     */
    private String climax;

    /**
     * 集尾悬念卡点描述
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
