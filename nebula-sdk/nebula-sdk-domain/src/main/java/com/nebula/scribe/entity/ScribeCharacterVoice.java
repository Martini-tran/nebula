package com.nebula.scribe.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 写作台角色音色档案表实体（对应表 {@code scribe_character_voice}）
 * 1. 为作品内每位角色维护声线定位、基准语速（字/秒）及外部 TTS 音色ID
 * 2. 供分镜台自动测算台词时长预警及有声动态预演使用
 *
 * @date: 2026-12-26 17:22:00
 * @author xiangqian
 */
@Data
@TableName("scribe_character_voice")
public class ScribeCharacterVoice implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 音色档案主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 角色设定条目ID（关联 scribe_lore_entry.id）
     */
    private Long characterId;

    /**
     * 声线人设定位描述
     */
    private String voiceTone;

    /**
     * 基准语速（单位：字/秒，默认 4.5）
     */
    private BigDecimal speakingRate;

    /**
     * 情绪表演基调描述
     */
    private String emotionStyle;

    /**
     * 外部 TTS 或克隆音色标识ID
     */
    private String ttsVoiceId;

    /**
     * 配音与音效搭配备注
     */
    private String sampleNote;

    /**
     * 创建人ID
     */
    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /**
     * 更新人ID
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    /**
     * 更新时间
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /**
     * 逻辑删除标记：0未删除、1已删除
     */
    @TableLogic
    private Integer deleted;

    /**
     * 逻辑删除时间
     */
    private LocalDateTime deleteTime;
}
