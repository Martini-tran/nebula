package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.util.List;

/**
 * 3D 模型动态筛选维度保存请求（新增或修改）
 */
@Data
public class ModelFacetSaveRequest {

    private Long id;

    @NotBlank(message = "维度编码不能为空")
    @Pattern(regexp = "^[a-zA-Z0-9_]{1,64}$", message = "维度编码仅支持字母、数字和下划线")
    private String key;

    @NotBlank(message = "维度名称不能为空")
    private String label;

    /** 绑定的分类编码列表，空表示全分类通用 */
    private List<String> categories;

    private List<OptionItem> options;

    private Integer sortOrder;

    private Boolean enabled;

    @Data
    public static class OptionItem {
        @NotBlank(message = "选项值不能为空")
        private String value;

        @NotBlank(message = "选项名称不能为空")
        private String label;
    }
}
