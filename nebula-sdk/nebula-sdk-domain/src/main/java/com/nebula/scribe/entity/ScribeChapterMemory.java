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
 * 写作台单章记忆卡表实体（对应表 {@code scribe_chapter_memory}，记忆层 L1）
 * 1. 将长篇章节浓缩为结构化摘要、关键事件、出场角色与章尾悬念钩子
 * 2. 通过 {@code sourceRevision} 对照章节当前修订号，标识记忆卡是否与正文同步
 *
 * @date: 2026-12-26 18:02:00
 * @author xiangqian
 */
@Data
@TableName("scribe_chapter_memory")
public class ScribeChapterMemory implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 单章记忆卡主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 关联章节ID（唯一约束，关联 scribe_chapter.id）
     */
    private Long chapterId;

    /**
     * 本章核心剧情摘要（建议 150~400 字）
     */
    private String summary;

    /**
     * 本章关键事实与转折列表，JSON 字符串数组结构
     */
    private String keyEvents;

    /**
     * 本章出场人物、场景或道具设定ID列表，JSON Long 数组结构
     */
    private String featuredLoreIds;

    /**
     * 章尾状态与悬念钩子（供下一章衔接）
     */
    private String endingHook;

    /**
     * 生成或更新该记忆卡时对应的章节修订号
     */
    private Long sourceRevision;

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
