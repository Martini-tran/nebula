package com.nebula.scribe.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 提示词采纳与精修缺陷反馈视图对象
 * 1. 供提示词工坊展示最近用户与 AI 审图反馈流水
 *
 * @date: 2026-12-27 23:28:00
 * @author xiangqian
 */
@Data
public class PromptFeedbackVO {

    /**
     * 反馈记录ID
     */
    private String id;

    /**
     * 提示词编码
     */
    private String promptCode;

    /**
     * 关联版本号
     */
    private Integer versionNo;

    /**
     * 反馈类型：adopted / rejected / refine_issue / manual_note
     */
    private String feedbackType;

    /**
     * 缺陷标签
     */
    private String issueTag;

    /**
     * 反馈文本或精修指令
     */
    private String feedbackText;

    /**
     * 关联作品ID
     */
    private String workId;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;
}
