package com.nebula.scribe.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 视觉定妆图集组响应视图对象（含组内有序参考图列表）
 * 1. 字段与前端 {@code CharacterImageGroup} 严格一致
 *
 * @date: 2026-12-26 17:24:00
 * @author xiangqian
 */
@Data
public class CastingGroupVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 定妆图集组主键ID（字符串化以兼容前端键名）
     */
    private String id;

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 关联设定条目ID（人物、场景或道具）
     */
    private Long characterId;

    /**
     * 图集组名称
     */
    private String name;

    /**
     * 造型、服化道或空间光线简述
     */
    private String description;

    /**
     * 适用剧集或场次范围
     */
    private String episodeScope;

    /**
     * 视觉画风编码
     */
    private String style;

    /**
     * 目标短剧画幅
     */
    private String aspectRatio;

    /**
     * 一致性正向生视频提示词
     */
    private String visualPrompt;

    /**
     * 负向排除提示词
     */
    private String negativePrompt;

    /**
     * 是否为该资产默认出片组
     */
    private Boolean isDefault;

    /**
     * 定妆状态：draft / locked
     */
    private String status;

    /**
     * 组内多张有序参考图列表
     */
    private List<CastingImageVO> images;

    /**
     * 最后更新时间
     */
    private LocalDateTime updateTime;
}
