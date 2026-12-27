package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 提示词效果反馈提交请求体
 * 1. 支持记录选定主图（{@code adopted}）、淘汰重抽（{@code rejected}）、精修改图缺陷（{@code refine_issue}）及人工备注（{@code manual_note}）
 * 2. 反馈记录会自动汇总至提示词指标并作为 AI 优化版本的核心依据
 *
 * @date: 2026-12-27 23:25:00
 * @author xiangqian
 */
@Data
public class PromptFeedbackRequest {

    /**
     * 反馈类型：adopted / rejected / refine_issue / manual_note
     */
    @NotBlank(message = "反馈类型不能为空")
    private String feedbackType;

    /**
     * 可选关联版本号（留空默认归属当前生效版本）
     */
    private Integer versionNo;

    /**
     * 可选缺陷分类标签：hands_anatomy / face_consistency / lighting / composition / text_artifact / style_drift / other
     */
    @Size(max = 64, message = "缺陷标签不能超过 64 字符")
    private String issueTag;

    /**
     * 具体精修指令或评审意见
     */
    @Size(max = 1000, message = "反馈内容不能超过 1000 字符")
    private String feedbackText;

    /**
     * 可选关联作品ID
     */
    private Long workId;
}
