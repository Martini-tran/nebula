package com.nebula.scribe.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 定妆组内单张参考图响应视图对象
 * 1. 字段与前端 {@code CharacterImageItem} 严格一致
 *
 * @date: 2026-12-26 17:24:00
 * @author xiangqian
 */
@Data
public class CastingImageVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 参考图主键ID（字符串化避免前端精度丢失）
     */
    private String id;

    /**
     * 图片访问 URL 或 DataURI
     */
    private String url;

    /**
     * 镜头视角角色编码
     */
    private String role;

    /**
     * 图片标题
     */
    private String label;

    /**
     * 生视频用途备注
     */
    private String note;

    /**
     * 是否为本组主参考图
     */
    private Boolean isPrimary;

    /**
     * 组内排序值
     */
    private Integer sortOrder;

    /**
     * 原始文件名
     */
    private String fileName;

    /**
     * 图片宽度（像素）
     */
    private Integer width;

    /**
     * 图片高度（像素）
     */
    private Integer height;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;
}
