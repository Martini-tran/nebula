package com.nebula.scribe.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 异步视频生成与 3D Depth 重绘任务响应视图对象
 * 1. 返回任务状态、进度、MinIO 永久成片直链、回写分镜的 Take ID、安全快照及可导出执行的 ComfyUI Workflow JSON
 *
 * @date: 2026-12-31 20:02:00
 * @author xiangqian
 */
@Data
public class VideoJobVO {

    /**
     * 任务主键 ID
     */
    private String id;

    /**
     * 所属作品 ID
     */
    private String workId;

    /**
     * 所属分镜集 ID
     */
    private String episodeId;

    /**
     * 目标分镜镜头 ID
     */
    private String shotId;

    /**
     * 可选关联 3D 渲染任务 ID
     */
    private String studio3dJobId;

    /**
     * 提供商编码
     */
    private String providerCode;

    /**
     * 工作流模板编码
     */
    private String workflowCode;

    /**
     * 生成模式
     */
    private String mode;

    /**
     * 外部任务 ID（如 ComfyUI prompt_id）
     */
    private String externalTaskId;

    /**
     * 状态：PENDING / SUBMITTED / RUNNING / UPLOADING / SUCCEEDED / FAILED
     */
    private String status;

    /**
     * 进度百分比（0~100）
     */
    private Integer progress;

    /**
     * MinIO 永久成片或首帧访问直链
     */
    private String resultUrl;

    /**
     * 自动回写目标分镜后生成的 Take ID
     */
    private String resultTakeId;

    /**
     * 失败错误信息
     */
    private String errorMessage;

    /**
     * 耗时（毫秒）
     */
    private Long costMs;

    /**
     * 不含敏感密钥的输入资产与控速参数快照
     */
    private Map<String, Object> requestSnapshot;

    /**
     * 编译后的可执行 ComfyUI Workflow JSON（详情或刚提交时返回，便于直接下载导入）
     */
    private String compiledWorkflowJson;

    /**
     * 创建时间
     */
    private LocalDateTime createdAt;

    /**
     * 更新时间
     */
    private LocalDateTime updatedAt;
}
