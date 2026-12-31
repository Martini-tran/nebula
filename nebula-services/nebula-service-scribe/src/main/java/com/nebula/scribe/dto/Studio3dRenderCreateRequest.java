package com.nebula.scribe.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 3D 渲染与出片任务创建请求对象
 * 1. 指定所属 3D 场景工程、可选单镜 ID 及出片路线与渲染采样规格
 * 2. 后端按出片路线自动初始化期望产物槽位清单
 *
 * @date: 2026-12-31 18:18:00
 * @author xiangqian
 */
@Data
public class Studio3dRenderCreateRequest {

    /**
     * 所属 3D 场景工程 ID
     */
    @NotNull(message = "请选择所属 3D 场景工程")
    private Long projectId;

    /**
     * 可选目标 3D 镜头 ID（为空表示整工程渲染序列）
     */
    private Long shotId;

    /**
     * 可选自定义镜头标签（为空时后端按选中镜头或默认整工程生成）
     */
    @Size(max = 200, message = "镜头标签最多 200 个字符")
    private String shotLabel;

    /**
     * 出片路线：blender_direct / depth_ai_restyle（为空继承工程默认）
     */
    private String pipelineMode;

    /**
     * 渲染引擎：eevee_next / cycles / workbench_depth（为空继承工程默认）
     */
    private String renderEngine;

    /**
     * 输出分辨率（如 720x1280、1080x1920、1920x1080）
     */
    @Size(max = 32, message = "分辨率格式过长")
    private String resolution;

    /**
     * 输出帧率（8~60）
     */
    @Min(value = 8, message = "帧率不能低于 8fps")
    @Max(value = 60, message = "帧率不能超过 60fps")
    private Integer fps;

    /**
     * 渲染采样数（1~2048）
     */
    @Min(value = 1, message = "采样数必须大于 0")
    @Max(value = 2048, message = "采样数不能超过 2048")
    private Integer samples;
}
