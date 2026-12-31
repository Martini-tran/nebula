package com.nebula.scribe.video;

import java.util.List;

/**
 * 统一视频生成与 3D Depth 重绘执行命令对象
 * 1. 聚合单镜首帧、尾帧、3D 深度视频、首帧深度图、角色定妆正脸列表及 M1 控速参数
 * 2. 透传至具体 {@link VideoGenerationProvider} 实现，屏蔽底层协议差异
 *
 * @param jobId                平台任务主键 ID
 * @param userId               作者用户 ID
 * @param workId               所属作品 ID
 * @param mode                 生成模式：depth_keyframe / first_last_frame / v2v_depth_control / i2v
 * @param workflowCode         工作流模板编码：wf_depth_keyframe / wf_i2v_first_last / wf_v2v_depth_ref
 * @param prompt               正向动作/画面提示词
 * @param negativePrompt       负向防漂移/防变形排除词
 * @param startFrameUrl        首帧图片地址（可空）
 * @param endFrameUrl          尾帧图片地址（可空）
 * @param depthVideoUrl        Blender 归一化深度图视频地址（可空）
 * @param depthFrame0Url       Blender 第 1 帧深度图地址（可空）
 * @param castingFaceUrls      自动聚合的角色定妆正脸参考图列表
 * @param width                目标输出宽度（像素）
 * @param height               目标输出高度（像素）
 * @param fps                  目标帧率（FPS）
 * @param durationSec          镜头时长（秒）
 * @param steps                采样步数
 * @param cfg                  提示词引导系数
 * @param motionStrength       运动幅度（0.1~1.0）
 * @param imageFidelity        原图/深度忠实度（0.1~1.0）
 * @param seed                 可复现随机种子
 * @param providerBaseUrl      可选调用方覆盖的提供商 API 根地址（如本机/云端 ComfyUI 地址）
 * @param providerApiKey       可选调用方覆盖的提供商鉴权密钥
 * @param compiledWorkflowJson 预编译的 ComfyUI Workflow JSON 文本
 * @date: 2026-12-31 19:55:00
 * @author xiangqian
 */
public record VideoGenerationCommand(
        /**
         * 平台任务主键 ID
         */
        Long jobId,
        /**
         * 作者用户 ID
         */
        Long userId,
        /**
         * 所属作品 ID
         */
        Long workId,
        /**
         * 生成模式
         */
        String mode,
        /**
         * 工作流模板编码
         */
        String workflowCode,
        /**
         * 正向提示词
         */
        String prompt,
        /**
         * 负向排除词
         */
        String negativePrompt,
        /**
         * 首帧图片地址
         */
        String startFrameUrl,
        /**
         * 尾帧图片地址
         */
        String endFrameUrl,
        /**
         * 3D 深度图视频地址
         */
        String depthVideoUrl,
        /**
         * 3D 首帧深度图地址
         */
        String depthFrame0Url,
        /**
         * 角色定妆正脸参考图列表
         */
        List<String> castingFaceUrls,
        /**
         * 目标输出宽度（像素）
         */
        int width,
        /**
         * 目标输出高度（像素）
         */
        int height,
        /**
         * 目标帧率（FPS）
         */
        int fps,
        /**
         * 镜头时长（秒）
         */
        int durationSec,
        /**
         * 采样步数
         */
        int steps,
        /**
         * 提示词引导系数
         */
        double cfg,
        /**
         * 运动幅度（0.1~1.0）
         */
        double motionStrength,
        /**
         * 原图或深度忠实度（0.1~1.0）
         */
        double imageFidelity,
        /**
         * 随机种子
         */
        long seed,
        /**
         * 可选覆盖提供商根地址
         */
        String providerBaseUrl,
        /**
         * 可选覆盖提供商密钥
         */
        String providerApiKey,
        /**
         * 预编译的 ComfyUI Workflow JSON 文本
         */
        String compiledWorkflowJson
) {
}
