package com.nebula.scribe.vo;

import lombok.Data;

import java.util.List;

/**
 * 3D 模型资产库动态分类与筛选维度 Schema 视图
 */
@Data
public class ModelSchemaVO {

    private List<CategoryItem> categories;

    private List<FacetItem> facets;

    @Data
    public static class CategoryItem {
        private Long id;
        private String value;
        private String label;
        private String icon;
        private Integer sortOrder;
        private Boolean enabled;
    }

    @Data
    public static class FacetItem {
        private Long id;
        private String key;
        private String label;
        private List<String> categories;
        private List<OptionItem> options;
        private Integer sortOrder;
        private Boolean enabled;
    }

    @Data
    public static class OptionItem {
        private String value;
        private String label;
    }
}
