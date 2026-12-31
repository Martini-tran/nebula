package com.nebula.scribe.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 3D 渲染任务状态与进度更新请求对象
 * 1. 供网页队列管理、桌面端桥接及 Blender CLI 脚本回调上报实时渲染进度与异常信息
 *
 * @date: 2026-12-31 18:18:00
 * @author xiangqian
 */
@Data
public class Studio3dRenderStatusRequest {

    /**
     * 目标状态：queued / running / succeeded / failed
     */
    @NotBlank(message = "任务状态不能为空")
    private String status;

    /**
     * 渲染进度百分比（0~100）
     */
    @Min(value = 0, message = "进度不能小于 0")
    @Max(value = 100, message = "进度不能大于 100")
    private Integer progress;

    /**
     * 失败或告警说明（仅异常时填写）
     */
    @Size(max = 1000, message = "错误信息最多 1000 个字符")
    private String errorMessage;
}
