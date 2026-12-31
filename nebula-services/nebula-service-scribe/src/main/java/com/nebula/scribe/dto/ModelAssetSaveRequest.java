package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 3D 模型资产新建/更新请求
 */
@Data
public class ModelAssetSaveRequest {

    @NotBlank(message = "模型名称不能为空")
    private String name;

    @NotBlank(message = "资产分类不能为空")
    private String category;

    private Map<String, String> facets;

    private List<String> tags;

    private String description;

    private String source;

    private String coverUrl;
}
