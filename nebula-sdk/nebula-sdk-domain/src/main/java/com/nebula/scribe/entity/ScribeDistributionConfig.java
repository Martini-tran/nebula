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
 * 写作台作品短剧发行总配置表实体（对应表 {@code scribe_distribution_config}）
 * 1. 按作品维护目标发行平台矩阵、商业化变现模式、免费试看集数及计划总集数
 * 2. 存储微短剧备案号、核心宣发卖点与默认通用话题标签配置
 *
 * @date: 2026-12-26 17:30:00
 * @author xiangqian
 */
@Data
@TableName("scribe_distribution_config")
public class ScribeDistributionConfig implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 发行配置主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属作品ID（唯一约束，一部作品一条配置）
     */
    private Long workId;

    /**
     * 已启用的发行平台列表，JSON 字符串数组结构（如 {@code ["hongguo","douyin"]}）
     */
    private String enabledPlatforms;

    /**
     * 变现模式取值：free_ad（免费广告分账）、freemium_paywall（免费+付费卡点）、platform_buyout（平台买断/承制）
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
     * 默认通用话题标签列表，JSON 字符串数组结构
     */
    private String defaultHashtags;

    /**
     * 计划全剧总集数
     */
    private Integer plannedTotalEpisodes;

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
