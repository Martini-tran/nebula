package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 保存单章记忆卡请求体（L1）
 * 1. 承载单章核心剧情摘要、关键事件列表、出场设定ID及章尾悬念钩子
 * 2. 支持作者手动维护、AI 自动提炼或外部 MCP 写完章节后直接回写
 *
 * @date: 2026-12-26 18:05:00
 * @author xiangqian
 */
@Data
public class ChapterMemorySaveRequest {

    /**
     * 本章核心剧情摘要
     */
    @NotBlank(message = "章节摘要不能为空")
    @Size(max = 2000, message = "章节摘要不能超过 2000 字")
    private String summary;

    /**
     * 本章关键事实与转折列表
     */
    @Size(max = 20, message = "关键事件最多 20 条")
    private List<@Size(max = 200, message = "单条事件不能超过 200 字") String> keyEvents;

    /**
     * 本章出场人物、场景或道具设定ID列表
     */
    private List<Long> featuredLoreIds;

    /**
     * 章尾状态与悬念钩子
     */
    @Size(max = 400, message = "章尾悬念不能超过 400 字")
    private String endingHook;

    /**
     * 可选指定来源章节修订号（不传时服务端自动读取该章当前最新修订号）
     */
    private Long sourceRevision;
}
