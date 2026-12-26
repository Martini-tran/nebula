package com.nebula.scribe.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 保存角色音色档案请求体
 * 1. 维护角色声线定位、基准语速（字/秒）、情绪基调与外部 TTS 音色标识
 *
 * @date: 2026-12-26 17:23:00
 * @author xiangqian
 */
@Data
public class CharacterVoiceSaveRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 声线人设定位描述
     */
    @NotBlank(message = "声线定位不能为空")
    @Size(max = 200, message = "声线定位不能超过200个字符")
    private String voiceTone;

    /**
     * 基准语速（单位：字/秒，范围 2.0 ~ 8.0，缺省 4.5）
     */
    @DecimalMin(value = "2.0", message = "基准语速不能低于 2.0 字/秒")
    @DecimalMax(value = "8.0", message = "基准语速不能超过 8.0 字/秒")
    private BigDecimal speakingRate;

    /**
     * 情绪表演基调
     */
    @Size(max = 240, message = "情绪基调不能超过240个字符")
    private String emotionStyle;

    /**
     * 外部 TTS 或克隆音色 ID
     */
    @Size(max = 120, message = "TTS 音色ID不能超过120个字符")
    private String ttsVoiceId;

    /**
     * 配音与音效搭配备注
     */
    @Size(max = 400, message = "备注不能超过400个字符")
    private String sampleNote;
}
