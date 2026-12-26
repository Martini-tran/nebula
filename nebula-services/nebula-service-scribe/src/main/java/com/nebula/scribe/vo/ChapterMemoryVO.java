package com.nebula.scribe.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 单章记忆卡响应视图（L1）
 * 1. 包含章节浓缩剧情摘要、关键事件、出场设定ID与章尾钩子
 * 2. 携带 {@code stale} 标记（当前章节修订号大于记忆卡来源修订号时为 true），提醒作者或 AI 刷新记忆卡
 *
 * @date: 2026-12-26 18:08:00
 * @author xiangqian
 */
@Data
public class ChapterMemoryVO {

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 关联章节ID
     */
    private Long chapterId;

    /**
     * 关联章节标题
     */
    private String chapterTitle;

    /**
     * 本章核心剧情摘要
     */
    private String summary;

    /**
     * 本章关键事实与转折列表
     */
    private List<String> keyEvents;

    /**
     * 本章出场人物、场景或道具设定ID列表
     */
    private List<Long> featuredLoreIds;

    /**
     * 章尾状态与悬念钩子
     */
    private String endingHook;

    /**
     * 记忆卡提炼时的章节修订号
     */
    private Long sourceRevision;

    /**
     * 章节当前最新修订号
     */
    private Long currentRevision;

    /**
     * 正文是否已在提炼记忆卡后发生修改：true待刷新、false已同步
     */
    private Boolean stale;

    /**
     * 最近更新时间
     */
    private LocalDateTime updateTime;
}
