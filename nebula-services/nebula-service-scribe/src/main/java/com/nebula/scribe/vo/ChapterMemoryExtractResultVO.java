package com.nebula.scribe.vo;

import lombok.Data;

import java.util.List;

/**
 * 章节正文一键提炼记忆响应视图
 * 1. 返回已自动落库的 L1 单章记忆卡，以及同步写入或更新的 L2 伏笔与实体状态快照摘要
 * 2. 通过 {@code mode} 标识本次使用大模型提炼（{@code ai}）还是无密钥本地启发式提炼（{@code heuristic}）
 *
 * @date: 2026-12-26 18:18:00
 * @author xiangqian
 */
@Data
public class ChapterMemoryExtractResultVO {

    /**
     * 提炼模式：ai（大模型提炼）/ heuristic（未启用模型时的本地启发式提炼）
     */
    private String mode;

    /**
     * 已落库的 L1 单章记忆卡
     */
    private ChapterMemoryVO chapterMemory;

    /**
     * 本次新登记或更新的 L2 伏笔列表
     */
    private List<ForeshadowingVO> extractedForeshadowings;

    /**
     * 本次更新的 L2 角色/实体状态快照列表
     */
    private List<EntityStateVO> updatedEntityStates;

    /**
     * 本次提炼消耗的 Token 数（本地启发式模式为 0）
     */
    private Integer tokensUsed;
}
