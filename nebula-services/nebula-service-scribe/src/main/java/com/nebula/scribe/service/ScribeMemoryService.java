package com.nebula.scribe.service;

import com.nebula.scribe.dto.ChapterMemorySaveRequest;
import com.nebula.scribe.dto.EntityStateSaveRequest;
import com.nebula.scribe.dto.ForeshadowingSaveRequest;
import com.nebula.scribe.dto.WritingStyleSaveRequest;
import com.nebula.scribe.vo.ChapterMemoryVO;
import com.nebula.scribe.vo.EntityStateVO;
import com.nebula.scribe.vo.ForeshadowingVO;
import com.nebula.scribe.vo.MemoryRecallHitVO;
import com.nebula.scribe.vo.WritingContextPackVO;
import com.nebula.scribe.vo.WritingStyleVO;

import java.util.List;
import java.util.Map;

/**
 * 长篇小说 4 层记忆业务服务接口
 * 1. 维护 L0 文风与硬规则、L1 单章记忆卡、L2 伏笔账本与角色/实体最新状态快照
 * 2. 提供 L0+L1+L2+L3 写作上下文统一装配与可插拔记忆检索能力，同时服务站内 AI 与外部 MCP
 *
 * @date: 2026-12-26 18:12:00
 * @author xiangqian
 */
public interface ScribeMemoryService {

    /**
     * 获取作品 L0 文风与硬规则记忆（未配置时返回空字段默认视图）
     *
     * @param workId 作品ID
     * @return 文风规则视图
     */
    WritingStyleVO getWritingStyle(Long workId);

    /**
     * 保存作品 L0 文风与硬规则记忆（存在则更新，不存在则创建）
     *
     * @param workId 作品ID
     * @param req    保存请求体
     * @return 保存后的文风规则视图
     */
    WritingStyleVO saveWritingStyle(Long workId, WritingStyleSaveRequest req);

    /**
     * 查询作品下全部 L1 单章记忆卡（按章节顺序排列，并计算是否过期 stale）
     *
     * @param workId 作品ID
     * @return 单章记忆卡列表
     */
    List<ChapterMemoryVO> listChapterMemories(Long workId);

    /**
     * 保存指定章节的 L1 单章记忆卡（存在则更新，不存在则创建）
     *
     * @param workId    作品ID
     * @param chapterId 章节ID
     * @param req       保存请求体
     * @return 保存后的单章记忆卡视图
     */
    ChapterMemoryVO saveChapterMemory(Long workId, Long chapterId, ChapterMemorySaveRequest req);

    /**
     * 查询作品 L2 伏笔账本（可按状态筛选，按未回收优先及重要度排序）
     *
     * @param workId 作品ID
     * @param status 可选状态过滤：open/paid_off/abandoned
     * @return 伏笔列表
     */
    List<ForeshadowingVO> listForeshadowings(Long workId, String status);

    /**
     * 新建 L2 伏笔记录
     *
     * @param workId 作品ID
     * @param req    伏笔保存请求体
     * @return 创建后的伏笔视图
     */
    ForeshadowingVO createForeshadowing(Long workId, ForeshadowingSaveRequest req);

    /**
     * 更新 L2 伏笔记录（如修改回收提示或标记已回收 paid_off）
     *
     * @param workId 作品ID
     * @param id     伏笔ID
     * @param req    伏笔保存请求体
     * @return 更新后的伏笔视图
     */
    ForeshadowingVO updateForeshadowing(Long workId, Long id, ForeshadowingSaveRequest req);

    /**
     * 逻辑删除 L2 伏笔记录
     *
     * @param workId 作品ID
     * @param id     伏笔ID
     */
    void deleteForeshadowing(Long workId, Long id);

    /**
     * 查询作品 L2 全部角色与关键实体最新状态快照
     *
     * @param workId 作品ID
     * @return 实体状态快照列表
     */
    List<EntityStateVO> listEntityStates(Long workId);

    /**
     * 保存指定设定条目的 L2 最新状态快照（存在则覆盖更新，不存在则创建）
     *
     * @param workId      作品ID
     * @param loreEntryId 设定条目ID
     * @param req         状态保存请求体
     * @return 保存后的实体状态快照视图
     */
    EntityStateVO saveEntityState(Long workId, Long loreEntryId, EntityStateSaveRequest req);

    /**
     * 逻辑删除指定设定条目的状态快照
     *
     * @param workId      作品ID
     * @param loreEntryId 设定条目ID
     */
    void deleteEntityState(Long workId, Long loreEntryId);

    /**
     * 按 L3 检索引擎检索作品历史记忆与正文片段
     *
     * @param workId       作品ID
     * @param query        检索词或场景描述
     * @param focusLoreIds 可选焦点设定条目ID列表
     * @param limit        最多返回条数
     * @return 按相关度排序的命中列表
     */
    List<MemoryRecallHitVO> searchMemory(Long workId, String query, List<Long> focusLoreIds, int limit);

    /**
     * 装配 L0+L1+L2+L3 完整写作上下文包，同时输出可直接注入大模型的结构化 Markdown 提示块
     *
     * @param workId        作品ID
     * @param chapterId     可选当前聚焦章节ID（用于精准定位上一章衔接尾段与前序记忆卡）
     * @param sceneHint     可选本场/本章剧情提示词（驱动 L3 精准召回）
     * @param focusLoreIds  可选本场出场角色/道具设定ID列表
     * @param maxRecallHits 可选 L3 最多召回条数（默认 6）
     * @return 完整写作上下文包
     */
    WritingContextPackVO assembleWritingContext(Long workId,
                                                Long chapterId,
                                                String sceneHint,
                                                List<Long> focusLoreIds,
                                                Integer maxRecallHits);

    /**
     * 按可选 Token 预算优先级装配 L0+L1+L2+L3 写作上下文包
     *
     * @param workId        作品ID
     * @param chapterId     可选当前聚焦章节ID
     * @param sceneHint     可选本场/本章剧情提示词
     * @param focusLoreIds  可选本场出场角色/道具设定ID列表
     * @param maxRecallHits 可选 L3 最多召回条数
     * @param tokenBudget   可选最大输出 Token 预算（大于 0 时按 L0 &gt; L2 &gt; L1 &gt; L3 优先级动态裁剪）
     * @return 完整写作上下文包
     */
    default WritingContextPackVO assembleWritingContext(Long workId,
                                                        Long chapterId,
                                                        String sceneHint,
                                                        List<Long> focusLoreIds,
                                                        Integer maxRecallHits,
                                                        Integer tokenBudget) {
        return assembleWritingContext(workId, chapterId, sceneHint, focusLoreIds, maxRecallHits);
    }

    /**
     * 全量重建作品的 L3 向量索引（用于存量作品回填或切换 Embedding 模型后重建）
     *
     * @param workId 作品ID
     * @return 重建统计信息
     */
    default Map<String, Object> reindexWorkMemory(Long workId) {
        return Map.of("workId", workId, "available", false, "indexedDocs", 0, "indexedChunks", 0);
    }
}
