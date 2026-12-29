package com.nebula.scribe.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.nebula.common.core.domain.R;
import com.nebula.scribe.dto.ChapterMemorySaveRequest;
import com.nebula.scribe.dto.EntityStateSaveRequest;
import com.nebula.scribe.dto.ForeshadowingSaveRequest;
import com.nebula.scribe.dto.WritingStyleSaveRequest;
import com.nebula.scribe.service.ScribeMemoryService;
import com.nebula.scribe.vo.ChapterMemoryVO;
import com.nebula.scribe.vo.EntityStateVO;
import com.nebula.scribe.vo.ForeshadowingVO;
import com.nebula.scribe.vo.MemoryRecallHitVO;
import com.nebula.scribe.vo.WritingContextPackVO;
import com.nebula.scribe.vo.WritingStyleVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 作者端长篇小说 4 层记忆控制器
 * 1. 提供 L0 文风硬规则、L1 单章记忆卡、L2 伏笔账本与角色/实体状态快照的维护接口
 * 2. 提供 L0+L1+L2+L3 写作上下文装配预览与 L3 记忆召回测试接口
 *
 * @date: 2026-12-26 18:12:00
 * @author xiangqian
 */
@RestController
@RequestMapping("/works/{workId}/memory")
@SaCheckLogin
@RequiredArgsConstructor
public class MemoryController {

    /**
     * 作品记忆服务
     */
    private final ScribeMemoryService memoryService;

    /**
     * 获取作品 L0 文风与硬规则记忆
     *
     * @param workId 作品ID
     * @return 文风规则视图
     */
    @GetMapping("/style")
    public R<WritingStyleVO> getStyle(@PathVariable Long workId) {
        return R.success(memoryService.getWritingStyle(workId));
    }

    /**
     * 保存作品 L0 文风与硬规则记忆
     *
     * @param workId 作品ID
     * @param req    保存请求体
     * @return 保存后的文风规则视图
     */
    @PutMapping("/style")
    public R<WritingStyleVO> saveStyle(@PathVariable Long workId,
                                       @RequestBody @Valid WritingStyleSaveRequest req) {
        return R.success(memoryService.saveWritingStyle(workId, req));
    }

    /**
     * 查询作品下全部 L1 单章记忆卡
     *
     * @param workId 作品ID
     * @return 单章记忆卡列表
     */
    @GetMapping("/chapters")
    public R<List<ChapterMemoryVO>> listChapterMemories(@PathVariable Long workId) {
        return R.success(memoryService.listChapterMemories(workId));
    }

    /**
     * 保存指定章节的 L1 单章记忆卡
     *
     * @param workId    作品ID
     * @param chapterId 章节ID
     * @param req       保存请求体
     * @return 保存后的单章记忆卡视图
     */
    @PutMapping("/chapters/{chapterId}")
    public R<ChapterMemoryVO> saveChapterMemory(@PathVariable Long workId,
                                                @PathVariable Long chapterId,
                                                @RequestBody @Valid ChapterMemorySaveRequest req) {
        return R.success(memoryService.saveChapterMemory(workId, chapterId, req));
    }

    /**
     * 查询作品 L2 伏笔账本（可按状态筛选）
     *
     * @param workId 作品ID
     * @param status 可选状态过滤：open/paid_off/abandoned
     * @return 伏笔列表
     */
    @GetMapping("/foreshadowings")
    public R<List<ForeshadowingVO>> listForeshadowings(@PathVariable Long workId,
                                                       @RequestParam(required = false) String status) {
        return R.success(memoryService.listForeshadowings(workId, status));
    }

    /**
     * 新建 L2 伏笔记录
     *
     * @param workId 作品ID
     * @param req    保存请求体
     * @return 新建后的伏笔视图
     */
    @PostMapping("/foreshadowings")
    public R<ForeshadowingVO> createForeshadowing(@PathVariable Long workId,
                                                  @RequestBody @Valid ForeshadowingSaveRequest req) {
        return R.success(memoryService.createForeshadowing(workId, req));
    }

    /**
     * 更新 L2 伏笔记录
     *
     * @param workId 作品ID
     * @param id     伏笔ID
     * @param req    保存请求体
     * @return 更新后的伏笔视图
     */
    @PutMapping("/foreshadowings/{id}")
    public R<ForeshadowingVO> updateForeshadowing(@PathVariable Long workId,
                                                  @PathVariable Long id,
                                                  @RequestBody @Valid ForeshadowingSaveRequest req) {
        return R.success(memoryService.updateForeshadowing(workId, id, req));
    }

    /**
     * 删除 L2 伏笔记录
     *
     * @param workId 作品ID
     * @param id     伏笔ID
     * @return 空成功响应
     */
    @DeleteMapping("/foreshadowings/{id}")
    public R<Void> deleteForeshadowing(@PathVariable Long workId, @PathVariable Long id) {
        memoryService.deleteForeshadowing(workId, id);
        return R.success();
    }

    /**
     * 查询作品 L2 角色与关键实体最新状态快照
     *
     * @param workId 作品ID
     * @return 状态快照列表
     */
    @GetMapping("/entity-states")
    public R<List<EntityStateVO>> listEntityStates(@PathVariable Long workId) {
        return R.success(memoryService.listEntityStates(workId));
    }

    /**
     * 保存指定设定条目的 L2 最新状态快照
     *
     * @param workId      作品ID
     * @param loreEntryId 设定条目ID
     * @param req         状态保存请求体
     * @return 保存后的状态快照视图
     */
    @PutMapping("/entity-states/{loreEntryId}")
    public R<EntityStateVO> saveEntityState(@PathVariable Long workId,
                                            @PathVariable Long loreEntryId,
                                            @RequestBody @Valid EntityStateSaveRequest req) {
        return R.success(memoryService.saveEntityState(workId, loreEntryId, req));
    }

    /**
     * 删除指定设定条目的状态快照
     *
     * @param workId      作品ID
     * @param loreEntryId 设定条目ID
     * @return 空成功响应
     */
    @DeleteMapping("/entity-states/{loreEntryId}")
    public R<Void> deleteEntityState(@PathVariable Long workId, @PathVariable Long loreEntryId) {
        memoryService.deleteEntityState(workId, loreEntryId);
        return R.success();
    }

    /**
     * 装配 L0+L1+L2+L3 写作上下文记忆包（供 AI 辅助及前台预览）
     *
     * @param workId        作品ID
     * @param chapterId     可选聚焦章节ID
     * @param sceneHint     可选本场剧情提示词
     * @param focusLoreIds  可选出场设定ID列表
     * @param maxRecallHits 可选 L3 最多召回条数
     * @return 完整写作上下文包
     */
    @GetMapping("/context")
    public R<WritingContextPackVO> assembleContext(@PathVariable Long workId,
                                                   @RequestParam(required = false) Long chapterId,
                                                   @RequestParam(required = false) String sceneHint,
                                                   @RequestParam(required = false) List<Long> focusLoreIds,
                                                   @RequestParam(required = false) Integer maxRecallHits,
                                                   @RequestParam(required = false) Integer tokenBudget) {
        return R.success(memoryService.assembleWritingContext(
                workId, chapterId, sceneHint, focusLoreIds, maxRecallHits, tokenBudget));
    }

    /**
     * 全量重建指定作品的 L3 向量索引（用于存量作品回填或切换 Embedding 模型后重建）
     *
     * @param workId 作品ID
     * @return 重建统计结果
     */
    @PostMapping("/reindex")
    public R<Map<String, Object>> reindex(@PathVariable Long workId) {
        return R.success(memoryService.reindexWorkMemory(workId));
    }

    /**
     * 按 L3 检索引擎测试作品记忆召回
     *
     * @param workId       作品ID
     * @param query        检索关键词或场景描述
     * @param focusLoreIds 可选焦点设定ID列表
     * @param limit        最多返回条数，默认 8
     * @return 命中条目列表
     */
    @GetMapping("/search")
    public R<List<MemoryRecallHitVO>> search(@PathVariable Long workId,
                                             @RequestParam(required = false) String query,
                                             @RequestParam(required = false) List<Long> focusLoreIds,
                                             @RequestParam(defaultValue = "8") int limit) {
        return R.success(memoryService.searchMemory(workId, query, focusLoreIds, limit));
    }
}
