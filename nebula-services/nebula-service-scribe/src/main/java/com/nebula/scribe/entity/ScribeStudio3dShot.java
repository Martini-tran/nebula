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
 * 3D 场景镜头编排实体（对应 {@code scribe_studio3d_shot}）
 * 1. 记录 3D 场景工程内的镜号、Blender 帧区间、机位运镜及动作路径备注
 * 2. 支持直连作品分镜集与目标镜头 ID，便于渲染产物一键回写分镜抽卡池
 *
 * @date: 2026-12-31 18:15:00
 * @author xiangqian
 */
@Data
@TableName("scribe_studio3d_shot")
public class ScribeStudio3dShot implements Serializable {

    /**
     * 序列化版本号
     */
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 3D 镜头主键 ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属 3D 场景工程 ID
     */
    private Long projectId;

    /**
     * 所属作者用户 ID
     */
    private Long userId;

    /**
     * 工程内排序序号
     */
    private Integer sortOrder;

    /**
     * 镜号（如 S01）
     */
    private String shotNo;

    /**
     * 镜头名称
     */
    private String title;

    /**
     * Blender 起始帧号（含）
     */
    private Integer startFrame;

    /**
     * Blender 结束帧号（含）
     */
    private Integer endFrame;

    /**
     * 机位与运镜说明
     */
    private String cameraMove;

    /**
     * 动作或路径约束备注
     */
    private String motionNote;

    /**
     * 可选直连作品分镜集 ID
     */
    private Long linkedEpisodeId;

    /**
     * 可选直连作品分镜镜头 ID
     */
    private Long linkedShotId;

    /**
     * 镜头状态：draft（草稿）、exported（已导出预演）、rendered（已渲染出片）
     */
    private String status;

    /**
     * 创建人用户 ID
     */
    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /**
     * 更新人用户 ID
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
    @TableLogic(value = "0", delval = "1")
    private Integer deleted;
}
