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
 * 写作台人物与设定关系边表实体（对应表 {@code scribe_lore_relation}）
 * 1. 描述作品下任意两个设定条目（人物/地点/势力/道具/规则）之间的有向关系边
 * 2. 归属校验统一走所属作品 {@code scribe_work.user_id}，本表不冗余用户ID
 *
 * @date: 2026-12-26 17:17:00
 * @author xiangqian
 */
@Data
@TableName("scribe_lore_relation")
public class ScribeLoreRelation implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 关系边主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 源设定条目ID（关联 scribe_lore_entry.id）
     */
    private Long sourceId;

    /**
     * 目标设定条目ID（关联 scribe_lore_entry.id）
     */
    private Long targetId;

    /**
     * 关系简短标签，如：旧识 / 师徒 / 佩带
     */
    private String label;

    /**
     * 关系类别取值：ally同盟、rival敌对、secret隐秘、belong归属、other关联
     */
    private String category;

    /**
     * 关系补充说明与伏笔备注
     */
    private String note;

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
