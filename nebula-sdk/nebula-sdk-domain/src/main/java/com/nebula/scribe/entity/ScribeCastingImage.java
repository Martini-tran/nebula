package com.nebula.scribe.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 写作台定妆组内参考图表实体（对应表 {@code scribe_casting_image}）
 * 1. 存储单个定妆图集组下的多张参考图（正面特写、三视图、全身、神态、空间全景等）
 * 2. 支持主参考图（Anchor）标记与组内稀疏排序
 *
 * @date: 2026-12-26 17:22:00
 * @author xiangqian
 */
@Data
@TableName("scribe_casting_image")
public class ScribeCastingImage implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 参考图主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 所属定妆图集组ID（关联 scribe_casting_group.id）
     */
    private Long groupId;

    /**
     * 图片访问地址或 DataURI
     */
    private String url;

    /**
     * 镜头视角角色取值：front/turnaround/full_body/profile/expression/action/establishing/lighting/detail/other
     */
    private String role;

    /**
     * 图片标题或视角说明
     */
    private String label;

    /**
     * 生视频用途备注
     */
    private String note;

    /**
     * 是否为本组主参考图：true是、false否
     */
    private Boolean isPrimary;

    /**
     * 组内排序值（按 1000 间隔稀疏分配）
     */
    private Integer sortOrder;

    /**
     * 原始上传文件名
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
     * 创建人ID
     */
    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /**
     * 更新人ID
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    /**
     * 更新时间
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /**
     * 逻辑删除标记：0未删除、1已删除
     */
    @TableLogic
    private Integer deleted;

    /**
     * 逻辑删除时间
     */
    private LocalDateTime deleteTime;
}
