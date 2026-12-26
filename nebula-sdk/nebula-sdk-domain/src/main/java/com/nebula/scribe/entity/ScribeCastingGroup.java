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
 * 写作台视觉定妆图集组表实体（对应表 {@code scribe_casting_group}）
 * 1. 按造型/时段组织人物、场景或道具的一组多张参考图
 * 2. 存储该造型组的短剧画风、画幅、一致性正向/负向提示词及定妆锁定状态
 *
 * @date: 2026-12-26 17:22:00
 * @author xiangqian
 */
@Data
@TableName("scribe_casting_group")
public class ScribeCastingGroup implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 定妆图集组主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 关联设定条目ID（对应人物、场景或道具，关联 scribe_lore_entry.id）
     */
    private Long characterId;

    /**
     * 图集组名称，如：常服定妆 · 城南捕快
     */
    private String name;

    /**
     * 造型、服化道或空间光线简述
     */
    private String description;

    /**
     * 适用剧集或场次范围，如：第 1-12 集
     */
    private String episodeScope;

    /**
     * 视觉画风取值：cinematic_ancient/cinematic_modern/guofeng_anime/cyber_noir/cel_anime/custom
     */
    private String style;

    /**
     * 目标短剧画幅取值：9:16、16:9、3:4、1:1
     */
    private String aspectRatio;

    /**
     * 角色或场景一致性正向提示词
     */
    private String visualPrompt;

    /**
     * 负向排除提示词
     */
    private String negativePrompt;

    /**
     * 是否为该资产默认出片组：true是、false否
     */
    private Boolean isDefault;

    /**
     * 定妆状态取值：draft草稿、locked已定妆
     */
    private String status;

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
