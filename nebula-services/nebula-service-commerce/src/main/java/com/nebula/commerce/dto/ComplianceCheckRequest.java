package com.nebula.commerce.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class ComplianceCheckRequest {

    @NotBlank(message = "待检测文本不能为空")
    private String text;

    private String platform = "douyin";

    private String category = "general";
}
