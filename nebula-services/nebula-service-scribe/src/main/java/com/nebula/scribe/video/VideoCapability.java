package com.nebula.scribe.video;

/**
 * 视频生成提供商能力声明枚举
 * 1. 用于标识不同后端执行引擎（ComfyUI / 商业视频 API / 离线 Workflow 导出）所支持的高控能力
 *
 * @date: 2026-12-31 19:55:00
 * @author xiangqian
 */
public enum VideoCapability {

    /**
     * 单首帧图生视频（I2V）
     */
    I2V,

    /**
     * 首尾帧双锚点控速过渡（First-Last-Frame）
     */
    FIRST_LAST_FRAME,

    /**
     * Blender 3D 深度图视频强控重绘（V2V Depth / VACE）
     */
    DEPTH_VIDEO_CONTROL,

    /**
     * 3D 第 1 帧深度图对齐生成电影级首帧（ControlNet Depth Keyframe）
     */
    DEPTH_KEYFRAME,

    /**
     * 自动透传角色定妆正脸图锁定人物身份防跑脸
     */
    CASTING_FACE_REFERENCE
}
