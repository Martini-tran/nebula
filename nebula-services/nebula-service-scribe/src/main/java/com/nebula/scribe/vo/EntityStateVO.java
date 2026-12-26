package com.nebula.scribe.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 人物与关键实体最新状态快照响应视图（L2）
 * 1. 展示设定条目的当前最新位置、伤势/修为/完好度、持有物品、阶段目标与秘密边界
 *
 * @date: 2026-12-26 18:08:00
 * @author xiangqian
 */
@Data
public class EntityStateVO {

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 关联设定条目ID
     */
    private Long loreEntryId;

    /**
     * 关联设定条目名称（冗余方便展示）
     */
    private String loreName;

    /**
     * 关联设定条目类型（character/item/faction/location/rule）
     */
    private String loreKind;

    /**
     * 截至哪一章的状态快照
     */
    private Long asOfChapterId;

    /**
     * 当前所在位置或归属地
     */
    private String currentLocation;

    /**
     * 当前最新核心状态描述
     */
    private String statusSummary;

    /**
     * 当前持有关键物品或线索列表
     */
    private List<String> possessions;

    /**
     * 当前阶段核心目标或动机
     */
    private String activeGoals;

    /**
     * 已知或未知的关键秘密边界
     */
    private String secretKnowledge;

    /**
     * 最近更新时间
     */
    private LocalDateTime updateTime;
}
