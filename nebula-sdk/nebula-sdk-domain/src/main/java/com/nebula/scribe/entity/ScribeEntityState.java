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
 * 写作台人物与关键实体最新状态快照表实体（对应表 {@code scribe_entity_state}，记忆层 L2）
 * 1. 按 {@code (workId, loreEntryId)} 维护每个角色、道具或势力截至最新章节的当前事实状态
 * 2. 防止 AI 续写时出现伤势、物品持有、地点与秘密知情边界前后矛盾（吃书）
 *
 * @date: 2026-12-26 18:02:00
 * @author xiangqian
 */
@Data
@TableName("scribe_entity_state")
public class ScribeEntityState implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 实体状态快照主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 关联设定条目ID（人物/物品/势力，关联 scribe_lore_entry.id）
     */
    private Long loreEntryId;

    /**
     * 截至哪一章的状态快照
     */
    private Long asOfChapterId;

    /**
     * 当前所处位置或归属地
     */
    private String currentLocation;

    /**
     * 当前最新核心状态（伤势、修为、身份暴露度、物品完好度等）
     */
    private String statusSummary;

    /**
     * 当前持有关键物品或线索列表，JSON 字符串数组结构
     */
    private String possessions;

    /**
     * 当前阶段核心目标或动机
     */
    private String activeGoals;

    /**
     * 已知或未知的关键秘密边界（防止角色说出尚不知晓的情报）
     */
    private String secretKnowledge;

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
