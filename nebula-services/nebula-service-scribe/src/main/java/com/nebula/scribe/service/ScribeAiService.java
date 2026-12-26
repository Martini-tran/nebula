package com.nebula.scribe.service;

import com.nebula.scribe.dto.AiGenerateRequest;
import com.nebula.scribe.vo.AiGenerateResultVO;
import com.nebula.scribe.vo.ChapterMemoryExtractResultVO;

import java.util.Map;

/**
 * 站内 AI 写作辅助与记忆自动提炼业务服务接口
 * 1. 基于 4 层记忆系统执行续写、润色、扩写、缩写、改写、找灵感、拆大纲、挑毛病与全书一致性体检
 * 2. 支持从章节正文一键提炼 L1 单章记忆卡与 L2 伏笔/角色状态更新（未配置模型时自动降级本地启发式提炼）
 *
 * @date: 2026-12-26 18:22:00
 * @author xiangqian
 */
public interface ScribeAiService {

    /**
     * 查询站内 AI 模型与 L3 检索引擎就绪状态
     *
     * @return 状态描述映射
     */
    Map<String, Object> status();

    /**
     * 触发一次站内 AI 写作辅助生成（自动注入该作品 4 层记忆上下文）
     *
     * @param req 生成请求体
     * @return 生成结果视图
     */
    AiGenerateResultVO generate(AiGenerateRequest req);

    /**
     * 执行全书一致性与防吃书体检（对照 L0 规则、L1 摘要、L2 伏笔与实体状态检查近期章节漏洞）
     *
     * @param workId 作品ID
     * @return 体检报告视图
     */
    AiGenerateResultVO checkConsistency(Long workId);

    /**
     * 从指定章节正文一键提炼 L1 单章记忆卡，并可选自动登记新伏笔与更新 L2 角色状态快照
     *
     * @param workId        作品ID
     * @param chapterId     章节ID
     * @param applyToLedger 是否同步将提炼出的伏笔与实体状态落入 L2 账本
     * @return 提炼与落库结果视图
     */
    ChapterMemoryExtractResultVO extractChapterMemory(Long workId, Long chapterId, boolean applyToLedger);
}
