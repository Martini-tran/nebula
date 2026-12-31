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
 * 3D 渲染与出片任务实体（对应 {@code scribe_studio3d_render_job}）
 * 1. 记录单镜或整工程的 Blender 渲染参数、进度与状态流转
 * 2. 以 JSON 清单持久化已上传至 MinIO 的成片视频、灰模预演、深度图视频与首帧深度图直链，并追踪回写分镜记录
 *
 * @date: 2026-12-31 18:15:00
 * @author xiangqian
 */
@Data
@TableName("scribe_studio3d_render_job")
public class ScribeStudio3dRenderJob implements Serializable {

    /**
     * 序列化版本号
     */
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 3D 渲染任务主键 ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属作者用户 ID
     */
    private Long userId;

    /**
     * 所属 3D 场景工程 ID
     */
    private Long projectId;

    /**
     * 所属工程名称快照
     */
    private String projectName;

    /**
     * 目标 3D 镜头 ID（为空表示整工程渲染序列）
     */
    private Long shotId;

    /**
     * 镜头标签快照
     */
    private String shotLabel;

    /**
     * 可选关联作品 ID
     */
    private Long workId;

    /**
     * 关联作品标题快照
     */
    private String workTitle;

    /**
     * 出片路线：blender_direct、depth_ai_restyle
     */
    private String pipelineMode;

    /**
     * 渲染引擎：eevee_next、cycles、workbench_depth
     */
    private String renderEngine;

    /**
     * 输出分辨率（如 720x1280、1920x1080）
     */
    private String resolution;

    /**
     * 输出帧率（FPS）
     */
    private Integer fps;

    /**
     * 渲染采样数（Samples）
     */
    private Integer samples;

    /**
     * 任务状态：queued（排队中）、running（渲染中）、succeeded（已完成）、failed（失败）
     */
    private String status;

    /**
     * 渲染进度百分比（0~100）
     */
    private Integer progress;

    /**
     * 产物清单 JSON 数组（包含 label、kind、fileName、url、fileSize、uploadedAt）
     */
    private String outputs;

    /**
     * 渲染失败错误详情
     */
    private String errorMessage;

    /**
     * 最近一次回写到的分镜集 ID
     */
    private Long pushedEpisodeId;

    /**
     * 最近一次回写到的分镜镜头 ID
     */
    private Long pushedShotId;

    /**
     * 最近一次回写分镜时间
     */
    private LocalDateTime pushedAt;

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
