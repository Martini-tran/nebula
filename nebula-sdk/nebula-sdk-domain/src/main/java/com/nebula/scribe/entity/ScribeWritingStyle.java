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
 * 写作台作品文风与硬规则记忆表实体（对应表 {@code scribe_writing_style}，记忆层 L0）
 * 1. 记录作品的叙事视角、语言基调、节奏断章规则与忌讳红线
 * 2. 每次站内 AI 生成与 MCP 写作上下文装配均常驻注入，确保长篇文风稳定不飘
 *
 * @date: 2026-12-26 18:02:00
 * @author xiangqian
 */
@Data
@TableName("scribe_writing_style")
public class ScribeWritingStyle implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 文风规则主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属作品ID（唯一约束，一部作品一条记录）
     */
    private Long workId;

    /**
     * 叙事视角与人称规范（如：第三人称有限视角·紧跟主角）
     */
    private String pov;

    /**
     * 语言基调与文风要求
     */
    private String tenseAndTone;

    /**
     * 节奏与章末断章规范
     */
    private String pacingRule;

    /**
     * 忌讳词与世界观红线列表，JSON 字符串数组结构
     */
    private String tabooRules;

    /**
     * 补充常驻写作提示词约束
     */
    private String promptRules;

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
