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
 * 写作台伏笔追踪账本表实体（对应表 {@code scribe_foreshadowing}，记忆层 L2）
 * 1. 记录作品中埋下的伏笔内容、优先级、埋设章节与计划/实际回收章节
 * 2. 写作上下文装配时主动注入所有 {@code open} 未回收伏笔，避免长篇挖坑忘填
 *
 * @date: 2026-12-26 18:02:00
 * @author xiangqian
 */
@Data
@TableName("scribe_foreshadowing")
public class ScribeForeshadowing implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 伏笔主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 伏笔简短标题
     */
    private String title;

    /**
     * 伏笔具体内容与埋设细节
     */
    private String detail;

    /**
     * 回收状态取值：open未回收、paid_off已回收、abandoned已废弃
     */
    private String status;

    /**
     * 重要度取值：high高、medium中、low低
     */
    private String priority;

    /**
     * 首次埋设章节ID
     */
    private Long plantedChapterId;

    /**
     * 实际回收章节ID（已回收时填写）
     */
    private Long payoffChapterId;

    /**
     * 计划回收时机或方向提示
     */
    private String payoffHint;

    /**
     * 关联人物、道具或地点设定ID列表，JSON Long 数组结构
     */
    private String relatedLoreIds;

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
