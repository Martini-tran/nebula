package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 保存作品全剧画风圣经请求体
 * 1. 维护全剧默认画风、目标画幅、色板光影、镜头语言与全局正负向提示词
 *
 * @date: 2026-12-26 17:23:00
 * @author xiangqian
 */
@Data
public class WorkStyleBibleSaveRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 默认短剧画风编码
     */
    @NotBlank(message = "默认画风不能为空")
    @Size(max = 32, message = "画风编码过长")
    private String style;

    /**
     * 默认目标画幅
     */
    @NotBlank(message = "默认画幅不能为空")
    @Size(max = 16, message = "画幅编码过长")
    private String aspectRatio;

    /**
     * 色彩与光影基调说明
     */
    @Size(max = 300, message = "色彩光影说明不能超过300个字符")
    private String paletteNote;

    /**
     * 统一镜头质感说明
     */
    @Size(max = 300, message = "镜头质感说明不能超过300个字符")
    private String cameraLanguage;

    /**
     * 全局正向生视频画风词缀
     */
    @Size(max = 2000, message = "全局画风词缀不能超过2000个字符")
    private String stylePrompt;

    /**
     * 全局负向排除词
     */
    @Size(max = 1000, message = "全局负向词不能超过1000个字符")
    private String negativePrompt;
}
