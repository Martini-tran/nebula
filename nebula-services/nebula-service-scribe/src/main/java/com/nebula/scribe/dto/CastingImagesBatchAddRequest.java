package com.nebula.scribe.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 批量向定妆组添加多张参考图请求体
 * 1. 承载一次上传或批量链接导入的多张图片项列表
 *
 * @date: 2026-12-26 17:23:00
 * @author xiangqian
 */
@Data
public class CastingImagesBatchAddRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 待批量追加的参考图项列表
     */
    @NotEmpty(message = "待添加图片列表不能为空")
    @Valid
    private List<CastingImageAddItem> items;

    /**
     * 单张待追加参考图数据项
     * 1. 描述参考图地址、镜头视角、标题、备注及尺寸信息
     *
     * @date: 2026-12-26 17:23:00
     * @author xiangqian
     */
    @Data
    public static class CastingImageAddItem implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * 图片访问地址或 DataURI
         */
        @NotBlank(message = "图片地址不能为空")
        private String url;

        /**
         * 镜头视角角色编码
         */
        @NotBlank(message = "参考视角不能为空")
        private String role;

        /**
         * 图片标题（可选）
         */
        @Size(max = 80, message = "图片标题不能超过80个字符")
        private String label;

        /**
         * 生视频用途备注（可选）
         */
        @Size(max = 400, message = "图片备注不能超过400个字符")
        private String note;

        /**
         * 是否设为主参考图（可选）
         */
        private Boolean isPrimary;

        /**
         * 原始文件名（可选）
         */
        @Size(max = 200, message = "文件名不能超过200个字符")
        private String fileName;

        /**
         * 图片宽度（像素，可选）
         */
        private Integer width;

        /**
         * 图片高度（像素，可选）
         */
        private Integer height;
    }
}
