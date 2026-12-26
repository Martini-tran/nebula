package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 新建视觉定妆图集组请求体
 * 1. 承载关联设定条目、造型组名称、短剧画风与画幅、提示词及默认/锁定标记
 * 2. 与前端 {@code CharacterImageGroupSaveRequest} 字段对齐
 *
 * @date: 2026-12-26 17:23:00
 * @author xiangqian
 */
@Data
public class CastingGroupSaveRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 关联设定条目ID（人物、场景或道具）
     */
    @NotNull(message = "关联设定条目不能为空")
    private Long characterId;

    /**
     * 图集组名称
     */
    @NotBlank(message = "图集组名称不能为空")
    @Size(max = 80, message = "图集组名称不能超过80个字符")
    private String name;

    /**
     * 造型、服化道或空间光线简述
     */
    @Size(max = 500, message = "造型说明不能超过500个字符")
    private String description;

    /**
     * 适用剧集或场次范围
     */
    @Size(max = 80, message = "适用范围不能超过80个字符")
    private String episodeScope;

    /**
     * 短剧视觉画风编码
     */
    @NotBlank(message = "视觉画风不能为空")
    @Size(max = 32, message = "画风编码过长")
    private String style;

    /**
     * 目标画幅：9:16 / 16:9 / 3:4 / 1:1
     */
    @NotBlank(message = "目标画幅不能为空")
    @Size(max = 16, message = "画幅编码过长")
    private String aspectRatio;

    /**
     * 正向一致性生视频提示词
     */
    @Size(max = 2000, message = "正向提示词不能超过2000个字符")
    private String visualPrompt;

    /**
     * 负向排除提示词
     */
    @Size(max = 1000, message = "负向提示词不能超过1000个字符")
    private String negativePrompt;

    /**
     * 是否设为该资产默认出片组
     */
    private Boolean isDefault;

    /**
     * 定妆状态：draft / locked
     */
    private String status;
}
