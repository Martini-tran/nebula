package com.nebula.scribe.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 3D 场景镜头新增与更新请求对象
 * 1. 定义单镜的镜号、名称、Blender 帧区间与运镜动作备注
 * 2. 支持直接绑定作品分镜集与目标镜头 ID
 *
 * @date: 2026-12-31 18:18:00
 * @author xiangqian
 */
@Data
public class Studio3dShotSaveRequest {

    /**
     * 镜号（如 S01）
     */
    @Size(max = 32, message = "镜号最多 32 个字符")
    private String shotNo;

    /**
     * 镜头名称
     */
    @NotBlank(message = "镜头名称不能为空")
    @Size(max = 160, message = "镜头名称最多 160 个字符")
    private String title;

    /**
     * Blender 起始帧号
     */
    @Min(value = 0, message = "起始帧不能为负数")
    private Integer startFrame;

    /**
     * Blender 结束帧号
     */
    @Min(value = 1, message = "结束帧必须大于等于 1")
    private Integer endFrame;

    /**
     * 机位与运镜说明
     */
    @Size(max = 200, message = "运镜说明最多 200 个字符")
    private String cameraMove;

    /**
     * 动作或路径约束备注
     */
    @Size(max = 500, message = "动作备注最多 500 个字符")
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
     * 镜头状态：draft / exported / rendered
     */
    private String status;
}
