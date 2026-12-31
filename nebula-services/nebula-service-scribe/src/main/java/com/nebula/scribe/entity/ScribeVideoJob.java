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
 * 异步视频生成与 3D Depth AI 重绘任务实体（对应 {@code scribe_video_job}）
 * 1. 记录单镜发起首尾帧、Depth 强控重绘或深度图生首帧的完整输入快照与编译后 ComfyUI Workflow
 * 2. 跟踪外部任务状态轮询、MinIO 永久转存直链与自动回写分镜抽卡池的 Take ID
 *
 * @date: 2026-12-31 19:55:00
 * @author xiangqian
 */
@Data
@TableName("scribe_video_job")
public class ScribeVideoJob implements Serializable {

    /**
     * 序列化版本号
     */
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 视频生成任务主键 ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属作者用户 ID
     */
    private Long userId;

    /**
     * 所属作品 ID
     */
    private Long workId;

    /**
     * 所属分镜集 ID
     */
    private Long episodeId;

    /**
     * 所属分镜镜头 ID
     */
    private Long shotId;

    /**
     * 可选关联 3D 渲染任务 ID
     */
    private Long studio3dJobId;

    /**
     * 视频提供商编码：comfyui_local / comfyui_cloud / workflow_export
     */
    private String providerCode;

    /**
     * 工作流模板编码：wf_depth_keyframe / wf_i2v_first_last / wf_v2v_depth_ref
     */
    private String workflowCode;

    /**
     * 生成模式：depth_keyframe / first_last_frame / v2v_depth_control / i2v
     */
    private String mode;

    /**
     * 本次输入资产地址与控速参数完整快照 JSON（便于复现与排障）
     */
    private String requestSnapshotJson;

    /**
     * 参数注入后的可执行 ComfyUI Workflow JSON
     */
    private String compiledWorkflowJson;

    /**
     * 外部服务商或 ComfyUI prompt_id
     */
    private String externalTaskId;

    /**
     * 状态机取值：PENDING / SUBMITTED / RUNNING / UPLOADING / SUCCEEDED / FAILED
     */
    private String status;

    /**
     * 执行进度百分比（0~100）
     */
    private Integer progress;

    /**
     * 永久归档 MinIO 后的产物直链
     */
    private String resultUrl;

    /**
     * 自动回写目标分镜抽卡池后生成的 Take ID
     */
    private String resultTakeId;

    /**
     * 失败原因说明
     */
    private String errorMessage;

    /**
     * 端到端耗时（单位：毫秒）
     */
    private Long costMs;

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
