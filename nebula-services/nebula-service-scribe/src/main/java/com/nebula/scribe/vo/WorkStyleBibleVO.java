package com.nebula.scribe.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 全剧画风圣经响应视图对象
 * 1. 字段与前端 {@code WorkStyleBible} 严格一致
 *
 * @date: 2026-12-26 17:24:00
 * @author xiangqian
 */
@Data
public class WorkStyleBibleVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 默认短剧视觉画风
     */
    private String style;

    /**
     * 默认目标画幅
     */
    private String aspectRatio;

    /**
     * 色彩与光影基调说明
     */
    private String paletteNote;

    /**
     * 统一镜头质感说明
     */
    private String cameraLanguage;

    /**
     * 全局生视频正向画风词缀
     */
    private String stylePrompt;

    /**
     * 全局负向排除词
     */
    private String negativePrompt;

    /**
     * 最后更新时间
     */
    private LocalDateTime updateTime;
}
