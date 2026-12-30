package com.nebula.commerce.dto;

import lombok.Data;

@Data
public class ApplyFormulaRequest {

    private String formulaCode;
    private Long talentId;
    private Long sceneId;
    private Boolean overwrite = Boolean.TRUE;
}
