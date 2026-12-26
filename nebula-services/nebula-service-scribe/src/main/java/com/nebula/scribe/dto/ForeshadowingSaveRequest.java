package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 新建或更新伏笔账本条目请求体（L2）
 * 1. 记录伏笔标题、埋设细节、回收状态、重要度、关联埋设/回收章节及涉及设定
 *
 * @date: 2026-12-26 18:05:00
 * @author xiangqian
 */
@Data
public class ForeshadowingSaveRequest {

    /**
     * 伏笔简短标题
     */
    @NotBlank(message = "伏笔标题不能为空")
    @Size(max = 120, message = "伏笔标题不能超过 120 字")
    private String title;

    /**
     * 伏笔具体内容与埋设细节
     */
    @NotBlank(message = "伏笔详情不能为空")
    @Size(max = 2000, message = "伏笔详情不能超过 2000 字")
    private String detail;

    /**
     * 回收状态：open/paid_off/abandoned（缺省为 open）
     */
    private String status;

    /**
     * 重要度：high/medium/low（缺省为 medium）
     */
    private String priority;

    /**
     * 首次埋设章节ID（可选）
     */
    private Long plantedChapterId;

    /**
     * 实际回收章节ID（可选）
     */
    private Long payoffChapterId;

    /**
     * 计划回收时机或方向提示
     */
    @Size(max = 400, message = "回收提示不能超过 400 字")
    private String payoffHint;

    /**
     * 关联人物、道具或地点设定ID列表
     */
    private List<Long> relatedLoreIds;
}
