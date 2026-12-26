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
 * 写作台故事时间线事件表实体（对应表 {@code scribe_timeline_event}）
 * 1. 按故事内真实发生顺序记录剧情事件、故事线分类与伏笔备忘
 * 2. 可选关联写作台章节与涉及的设定条目集合，与章节叙述顺序构成双轴
 *
 * @date: 2026-12-26 17:17:00
 * @author xiangqian
 */
@Data
@TableName("scribe_timeline_event")
public class ScribeTimelineEvent implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 时间线事件主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 故事内时间标签（自由文本，如「三年前 · 霜降夜」）
     */
    private String timeLabel;

    /**
     * 事件标题
     */
    private String title;

    /**
     * 事件经过、因果与伏笔备忘
     */
    private String summary;

    /**
     * 所属故事线取值：main主线、sub支线、hidden暗线、flashback回忆
     */
    private String track;

    /**
     * 关联章节ID（可选，关联 scribe_chapter.id）
     */
    private Long chapterId;

    /**
     * 涉及的设定条目ID数组，JSON 文本，如 [1,3,5]
     */
    private String loreIds;

    /**
     * 故事内排序值（按 1000 间隔稀疏分配）
     */
    private Integer sortOrder;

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
