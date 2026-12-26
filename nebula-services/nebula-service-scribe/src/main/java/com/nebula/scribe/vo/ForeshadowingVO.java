package com.nebula.scribe.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 伏笔追踪账本条目响应视图（L2）
 * 1. 展示伏笔标题、埋设细节、回收状态、重要度、埋设/回收章节及关联设定
 *
 * @date: 2026-12-26 18:08:00
 * @author xiangqian
 */
@Data
public class ForeshadowingVO {

    /**
     * 伏笔主键ID
     */
    private Long id;

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 伏笔简短标题
     */
    private String title;

    /**
     * 伏笔具体内容与埋设细节
     */
    private String detail;

    /**
     * 回收状态：open/paid_off/abandoned
     */
    private String status;

    /**
     * 重要度：high/medium/low
     */
    private String priority;

    /**
     * 首次埋设章节ID
     */
    private Long plantedChapterId;

    /**
     * 实际回收章节ID
     */
    private Long payoffChapterId;

    /**
     * 计划回收时机或方向提示
     */
    private String payoffHint;

    /**
     * 关联人物/道具/地点设定ID列表
     */
    private List<Long> relatedLoreIds;

    /**
     * 最近更新时间
     */
    private LocalDateTime updateTime;
}
