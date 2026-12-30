package com.nebula.commerce.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PromptRenderResultVO {

    private String promptCode;
    private String name;
    private Integer versionNo;
    private String renderedPrompt;
    private String negativePrompt;
    private List<String> missingVariables;
}
