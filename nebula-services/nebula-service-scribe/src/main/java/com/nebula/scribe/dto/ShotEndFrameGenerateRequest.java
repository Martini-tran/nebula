package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 基于首帧单步图生图（I2I）生成一致尾帧请求对象（M2 闭环）
 * 1. 强制以当前镜头首帧为主参考图，仅施加单步动作位移描述生成终点尾帧，避免文生图重画造成首尾穿帮
 *
 * @date: 2026-12-31 20:02:00
 * @author xiangqian
 */
@Data
public class ShotEndFrameGenerateRequest {

    /**
     * 单步变化描述（如：保持车辆位于轨道上方与背景不变，车辆沿轨道向前推进约 1/3 画面长度）
     */
    @NotBlank(message = "请填写尾帧相对于首帧的单步变化描述")
    @Size(max = 1000, message = "单步变化描述最多 1000 个字符")
    private String deltaPrompt;

    /**
     * 可选显式指定基准首帧 URL（留空自动取当前镜头选中的 keyframe）
     */
    private String sourceKeyframeUrl;

    /**
     * 可选画幅比例覆写（留空继承分镜集画幅）
     */
    private String aspectRatio;

    /**
     * 是否自动附加镜头绑定角色定妆正脸作为辅助参考图（默认 true）
     */
    private Boolean attachCastingRefs;

    /**
     * 生成后是否设为尾帧槽位当前采用版本（默认 true）
     */
    private Boolean select;

    /**
     * 可选备注
     */
    @Size(max = 300, message = "备注最多 300 个字符")
    private String note;
}
