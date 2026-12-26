package com.nebula.scribe.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 角色音色档案响应视图对象
 * 1. 字段与前端 {@code CharacterVoiceProfile} 严格一致
 *
 * @date: 2026-12-26 17:24:00
 * @author xiangqian
 */
@Data
public class CharacterVoiceVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 角色设定条目ID
     */
    private Long characterId;

    /**
     * 声线人设定位描述
     */
    private String voiceTone;

    /**
     * 基准语速（单位：字/秒）
     */
    private BigDecimal speakingRate;

    /**
     * 情绪演艺基调
     */
    private String emotionStyle;

    /**
     * 外部 TTS 或克隆音色 ID
     */
    private String ttsVoiceId;

    /**
     * 配音与音效搭配备注
     */
    private String sampleNote;

    /**
     * 最后更新时间
     */
    private LocalDateTime updateTime;
}
