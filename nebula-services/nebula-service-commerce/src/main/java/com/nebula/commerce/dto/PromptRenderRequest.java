package com.nebula.commerce.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.Map;

@Data
public class PromptRenderRequest {

    @NotBlank(message = "promptCode 不能为空")
    private String promptCode;

    private Map<String, String> variables;
}
