package com.nebula.scribe.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 灵感转正沉淀记录数据结构
 * 1. 以 JSON 对象数组形式存储在 {@code scribe_idea.promotions} 字段中
 * 2. 追溯灵感转正后的目标实体类型、目标 ID、展示名称及归属作品
 *
 * @date: 2026-12-31 15:39:00
 * @author xiangqian
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class IdeaPromotionDTO {

    /**
     * 转正记录唯一标识
     */
    private String id;

    /**
     * 目标实体类型取值：work新作品、lore设定库、foreshadowing伏笔、chapter大纲章
     */
    private String targetType;

    /**
     * 目标实体主键ID
     */
    private String targetId;

    /**
     * 目标实体展示标题或名称
     */
    private String targetLabel;

    /**
     * 目标所属作品ID（可为空）
     */
    private Long workId;

    /**
     * 目标所属作品名称（可为空）
     */
    private String workTitle;

    /**
     * 转正时间（ISO-8601 字符串）
     */
    private String promotedAt;
}
