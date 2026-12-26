package com.nebula.scribe.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 更新视觉定妆图集组请求体（支持局部字段更新）
 * 1. 支持完整表单修改，也支持单独切换锁定状态（status）或默认出片组（isDefault）
 *
 * @date: 2026-12-26 17:23:00
 * @author xiangqian
 */
@Data
public class CastingGroupUpdateRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 图集组名称（非空时更新）
     */
    @Size(max = 80, message = "图集组名称不能超过80个字符")
    private String name;

    /**
     * 造型说明（非空时更新）
     */
    @Size(max = 500, message = "造型说明不能超过500个字符")
    private String description;

    /**
     * 适用剧集或场次范围
     */
    @Size(max = 80, message = "适用范围不能超过80个字符")
    private String episodeScope;

    /**
     * 视觉画风编码
     */
    @Size(max = 32, message = "画风编码过长")
    private String style;

    /**
     * 目标画幅
     */
    @Size(max = 16, message = "画幅编码过长")
    private String aspectRatio;

    /**
     * 正向一致性提示词
     */
    @Size(max = 2000, message = "正向提示词不能超过2000个字符")
    private String visualPrompt;

    /**
     * 负向排除提示词
     */
    @Size(max = 1000, message = "负向提示词不能超过1000个字符")
    private String negativePrompt;

    /**
     * 是否设为默认出片组
     */
    private Boolean isDefault;

    /**
     * 定妆状态：draft / locked
     */
    private String status;
}
