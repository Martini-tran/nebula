package com.nebula.scribe.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 提交异步视频生成 / 3D Depth AI 重绘任务请求对象（M4 闭环）
 * 1. 未传素材地址时自动从目标分镜镜头的 Takes 池与角色定妆正脸资产聚合补全
 * 2. 支持指定 ComfyUI 在线地址或选择 {@code workflow_export} 离线编译导出模式
 *
 * @date: 2026-12-31 20:02:00
 * @author xiangqian
 */
@Data
public class VideoJobSubmitRequest {

    /**
     * 所属作品 ID
     */
    @NotNull(message = "作品 ID 不能为空")
    private Long workId;

    /**
     * 所属分镜集 ID
     */
    @NotNull(message = "分镜集 ID 不能为空")
    private Long episodeId;

    /**
     * 目标分镜镜头 ID
     */
    @NotNull(message = "分镜镜头 ID 不能为空")
    private Long shotId;

    /**
     * 可选来源 3D 渲染任务 ID
     */
    private Long studio3dJobId;

    /**
     * 提供商编码：comfyui / workflow_export（留空在已配 ComfyUI 时走 comfyui，否则自动降级 workflow_export）
     */
    private String providerCode;

    /**
     * 工作流模板编码：wf_v2v_depth_ref / wf_i2v_first_last / wf_depth_keyframe（留空按 mode 自动推导）
     */
    private String workflowCode;

    /**
     * 生成模式：v2v_depth_control / first_last_frame / depth_keyframe / i2v
     */
    private String mode;

    /**
     * 可选正向提示词覆写（留空自动读取镜头 videoPrompt 或 imagePrompt）
     */
    private String prompt;

    /**
     * 可选负向提示词覆写（留空合并画风圣经负向词与防漂移护栏）
     */
    private String negativePrompt;

    /**
     * 可选首帧图片地址覆写（留空自动取镜头选定 keyframe）
     */
    private String startFrameUrl;

    /**
     * 可选尾帧图片地址覆写（留空自动取镜头选定 end_frame）
     */
    private String endFrameUrl;

    /**
     * 可选 Blender 深度图视频地址覆写（留空自动取镜头选定 depth_video）
     */
    private String depthVideoUrl;

    /**
     * 可选 Blender 首帧深度图地址覆写（留空自动取镜头选定 depth_frame0）
     */
    private String depthFrame0Url;

    /**
     * 是否自动聚合镜头绑定角色定妆正脸作为主体参考（默认 true）
     */
    private Boolean attachCastingRefs;

    /**
     * 目标帧率（默认 16）
     */
    @Min(value = 8, message = "帧率不能低于 8fps")
    @Max(value = 60, message = "帧率不能超过 60fps")
    private Integer fps;

    /**
     * 镜头时长（秒，留空继承分镜镜头 durationSec）
     */
    @Min(value = 1, message = "时长不能低于 1 秒")
    @Max(value = 30, message = "单次视频生成时长不能超过 30 秒")
    private Integer durationSec;

    /**
     * 推理采样步数（默认 24）
     */
    @Min(value = 4, message = "步数不能少于 4")
    @Max(value = 100, message = "步数不能超过 100")
    private Integer steps;

    /**
     * 提示词引导系数 CFG（默认 6.0）
     */
    @DecimalMin(value = "1.0", message = "CFG 不能低于 1.0")
    @DecimalMax(value = "20.0", message = "CFG 不能高于 20.0")
    private Double cfg;

    /**
     * 运动幅度（0.1~1.0，留空继承镜头 videoConfig.motionStrength）
     */
    @DecimalMin(value = "0.1", message = "运动幅度不能低于 0.1")
    @DecimalMax(value = "1.0", message = "运动幅度不能高于 1.0")
    private Double motionStrength;

    /**
     * 原图/深度忠实度（0.1~1.0，留空继承镜头 videoConfig.imageFidelity）
     */
    @DecimalMin(value = "0.1", message = "忠实度不能低于 0.1")
    @DecimalMax(value = "1.0", message = "忠实度不能高于 1.0")
    private Double imageFidelity;

    /**
     * 可选随机种子（留空随机生成）
     */
    private Long seed;

    /**
     * 可选本次请求覆盖的 ComfyUI API 根地址（如 http://127.0.0.1:8188 或云端节点地址）
     */
    private String providerBaseUrl;

    /**
     * 可选本次请求覆盖的 ComfyUI 鉴权密钥（仅内存透传，不落库）
     */
    private String providerApiKey;
}
