package com.nebula.commerce.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class PromptFeedbackRequest {

    @NotBlank(message = "promptCode 不能为空")
    private String promptCode;

    @NotBlank(message = "feedbackType 不能为空")
    private String feedbackType;

    private String issueTag;
    private String feedbackText;
    private Long projectId;
}
