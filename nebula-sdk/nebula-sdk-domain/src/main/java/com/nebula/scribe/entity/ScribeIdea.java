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
 * 写作台灵感池表实体（对应表 {@code scribe_idea}）
 * 1. 承接从 0 到 1 的创作构思，支持不绑定作品的独立脑洞及挂靠具体作品的待写灵感
 * 2. 记录四级成熟度演进、孵化追记/AI 追问、碰撞来源与转正沉淀去向
 *
 * @date: 2026-12-31 15:36:00
 * @author xiangqian
 */
@Data
@TableName("scribe_idea")
public class ScribeIdea implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 灵感主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属作者用户ID
     */
    private Long userId;

    /**
     * 可选归属作品ID（为空表示独立脑洞/开书前想法）
     */
    private Long workId;

    /**
     * 可选简短标题
     */
    private String title;

    /**
     * 核心灵感正文（支持多段纯文本或轻量 Markdown）
     */
    private String content;

    /**
     * 灵感类型取值：premise开书脑洞、plot情节、character人物、dialogue台词、world设定、memo随笔
     */
    private String kind;

    /**
     * 四级成熟度取值：seed种子、clue线索、scene场景、ready可写
     */
    private String maturity;

    /**
     * 生命周期状态取值：active养护中、used已采用、archived已归档
     */
    private String status;

    /**
     * 标签列表，JSON String 数组结构
     */
    private String tags;

    /**
     * 是否置顶：true 置顶、false 不置顶
     */
    private Boolean pinned;

    /**
     * 孵化追记与 AI 追问记录列表，JSON 对象数组结构（id/role/content/createTime）
     */
    private String notes;

    /**
     * 转正沉淀记录列表，JSON 对象数组结构（id/targetType/targetId/targetLabel/workId/workTitle/promotedAt）
     */
    private String promotions;

    /**
     * 碰撞合并来源灵感 ID 列表，JSON Long 数组结构
     */
    private String mergedFromIds;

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
