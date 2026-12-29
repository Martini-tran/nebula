package com.nebula.scribe.vo;

import lombok.Data;

import java.util.List;

/**
 * 长篇小说 4 层写作上下文聚合包响应视图
 * 1. 统一装配 L0 文风硬规则、L1 滚动记忆卡与上章衔接尾段、L2 未回收伏笔与实体状态快照、L3 相关细节召回
 * 2. 同时供站内 AI 辅助生成、外部 MCP 客户端（{@code get_writing_context}）及前端记忆上下文预览使用
 *
 * @date: 2026-12-26 18:08:00
 * @author xiangqian
 */
@Data
public class WritingContextPackVO {

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 作品标题
     */
    private String workTitle;

    /**
     * 作品形态：novel/script/short_drama/world_ip
     */
    private String workType;

    /**
     * 当前生效的 L3 检索引擎标识（如 {@code keyword}，升级向量检索后为 {@code vector_rag}）
     */
    private String retrieverType;

    /**
     * 当前上下文包估算 Token 数（用于预算控制与前端提示）
     */
    private Integer estimatedTokens;

    /**
     * 本次装配指定的 Token 预算上限（未传时为 null）
     */
    private Integer tokenBudget;

    /**
     * 本次装配是否触发了按优先级预算裁剪
     */
    private Boolean trimmedByBudget;

    /**
     * L0：作品文风与硬规则记忆
     */
    private WritingStyleVO l0Style;

    /**
     * L0：已固定核心设定条目列表
     */
    private List<LoreEntryVO> l0PinnedLore;

    /**
     * L1：按章节顺序截取的近期单章记忆卡列表
     */
    private List<ChapterMemoryVO> l1RecentMemories;

    /**
     * L1：上一章末尾原文衔接片段（用于保持文笔与情绪连续）
     */
    private String l1PreviousChapterTail;

    /**
     * L1：当前聚焦章节标题（指定 chapterId 时填写）
     */
    private String l1CurrentChapterTitle;

    /**
     * L2：当前尚未回收（open）的高优伏笔列表
     */
    private List<ForeshadowingVO> l2OpenForeshadowings;

    /**
     * L2：角色与关键实体最新状态快照列表
     */
    private List<EntityStateVO> l2EntityStates;

    /**
     * L3：按场景提示词与焦点角色召回的前文相关细节片段
     */
    private List<MemoryRecallHitVO> l3RecallHits;

    /**
     * 已排版好的结构化 Markdown 记忆提示块（可直接注入大模型 System/Context Prompt）
     */
    private String renderedPrompt;
}
