package com.nebula.scribe.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 单镜图生视频结构化控速与防漂移配置（M1）
 * 1. 将运动模式、速度档位、运动幅度、原图忠实度与提示词语言路由从自由文本中解耦
 * 2. 序列化为 JSON 存于 {@code scribe_storyboard_shot.video_config}，向后兼容历史分镜数据
 *
 * @date: 2026-12-30 13:50:00
 * @author xiangqian
 */
@Data
public class ShotVideoConfigDTO {

    /**
     * 视频生成模式：i2v（纯首帧）/ first_last_frame（首尾帧）/ v2v_depth_control（3D深度图驱动）
     */
    @Size(max = 32, message = "生成模式编码过长")
    private String mode;

    /**
     * 运动速度档位：very_slow / slow / normal
     */
    @Size(max = 24, message = "速度档位编码过长")
    private String speed;

    /**
     * 运动幅度（0.1 ~ 1.0，越低越稳，默认 0.35）
     */
    @DecimalMin(value = "0.1", message = "运动幅度最小为 0.1")
    @DecimalMax(value = "1.0", message = "运动幅度最大为 1.0")
    private Double motionStrength;

    /**
     * 原图忠实度（0.1 ~ 1.0，越高越贴合首帧，默认 0.85）
     */
    @DecimalMin(value = "0.1", message = "原图忠实度最小为 0.1")
    @DecimalMax(value = "1.0", message = "原图忠实度最大为 1.0")
    private Double imageFidelity;

    /**
     * 视频提示词语言路由：auto（欧美/非东亚主角自动走 en）/ zh / en
     */
    @Size(max = 16, message = "提示词语言路由编码过长")
    private String promptLang;

    /**
     * 可选：极短身份或空间物理锁词（如 "the same European man" / "车轮始终紧贴轨道上方"）
     */
    @Size(max = 200, message = "身份/空间锁词不能超过 200 字")
    private String stabilityAnchor;

    /**
     * 是否自动透传本镜绑定角色定妆正脸图作为主体参考
     */
    private Boolean attachCastingRefs;
}
