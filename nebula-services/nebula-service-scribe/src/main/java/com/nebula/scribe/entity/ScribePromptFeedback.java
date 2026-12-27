package com.nebula.scribe.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 写作台提示词采纳与精修缺陷反馈实体（对应表 {@code scribe_prompt_feedback}）
 * 1. 记录选定主图（{@code adopted}）、淘汰重抽（{@code rejected}）、精修改图缺陷（{@code refine_issue}）及人工评审备注（{@code manual_note}）
 * 2. 为 AI 提示词诊断与自动生成 {@code vNext} 候选优化版本提供结构化问题样本
 *
 * @date: 2026-12-27 23:22:00
 * @author xiangqian
 */
@Data
@TableName("scribe_prompt_feedback")
public class ScribePromptFeedback implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 提示词编码
     */
    private String promptCode;

    /**
     * 关联提示词版本号（可为空，表示当时生效版本）
     */
    private Integer versionNo;

    /**
     * 反馈类型：adopted / rejected / refine_issue / manual_note
     */
    private String feedbackType;

    /**
     * 缺陷分类标签：hands_anatomy / face_consistency / lighting / composition / text_artifact / style_drift / other
     */
    private String issueTag;

    /**
     * 具体精修指令或评审反馈文本
     */
    private String feedbackText;

    /**
     * 关联作品ID
     */
    private Long workId;

    /**
     * 反馈提交用户ID
     */
    private Long userId;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
