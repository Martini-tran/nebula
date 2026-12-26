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
 * 写作台全剧画风圣经表实体（对应表 {@code scribe_style_bible}）
 * 1. 每部作品维护一条全局视觉规范，供分镜台拼装单镜生视频提示词时自动继承
 * 2. 涵盖默认画风、目标画幅、色板光影、镜头语言与全局正负向提示词
 *
 * @date: 2026-12-26 17:22:00
 * @author xiangqian
 */
@Data
@TableName("scribe_style_bible")
public class ScribeStyleBible implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 画风圣经主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属作品ID（唯一）
     */
    private Long workId;

    /**
     * 默认短剧视觉画风
     */
    private String style;

    /**
     * 默认目标画幅：9:16、16:9、3:4、1:1
     */
    private String aspectRatio;

    /**
     * 色彩与光影基调说明
     */
    private String paletteNote;

    /**
     * 统一镜头质感说明
     */
    private String cameraLanguage;

    /**
     * 全局生视频正向画风词缀
     */
    private String stylePrompt;

    /**
     * 全局负向排除提示词
     */
    private String negativePrompt;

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
