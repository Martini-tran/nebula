package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 3D 模型动态分类保存请求（新增或修改）
 */
@Data
public class ModelCategorySaveRequest {

    private Long id;

    @NotBlank(message = "分类编码不能为空")
    @Pattern(regexp = "^[a-zA-Z0-9_-]{1,64}$", message = "分类编码仅支持字母、数字、下划线和短横线")
    private String code;

    @NotBlank(message = "分类名称不能为空")
    private String label;

    private String icon;

    private Integer sortOrder;

    private Boolean enabled;
}
