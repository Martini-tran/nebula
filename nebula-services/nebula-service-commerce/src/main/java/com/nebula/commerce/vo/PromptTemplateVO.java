package com.nebula.commerce.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PromptTemplateVO {

    private Long id;
    private String promptCode;
    private String name;
    private String role;
    private String content;
    private String variables;
    private String remark;

    private String stage;
    private String category;
    private String style;
    private String modelFamily;
    private String tags;
    private String negativePrompt;
    private String status;
    private Integer activeVersion;
    private Integer adoptedCount;
    private Integer rejectedCount;
    private Integer refineCount;
}
