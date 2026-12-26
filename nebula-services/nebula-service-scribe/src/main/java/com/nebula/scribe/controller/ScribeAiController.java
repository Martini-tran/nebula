package com.nebula.scribe.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.nebula.common.core.domain.R;
import com.nebula.scribe.dto.AiGenerateRequest;
import com.nebula.scribe.service.ScribeAiService;
import com.nebula.scribe.vo.AiGenerateResultVO;
import com.nebula.scribe.vo.ChapterMemoryExtractResultVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 作者端 AI 写作辅助与章节记忆提炼控制器
 * 1. 对齐前端 {@code ai.ts} 提供 {@code POST /ai/generate} 与 {@code POST /ai/works/{workId}/consistency-check}
 * 2. 提供章节正文一键提炼 L1/L2 记忆卡接口及站内 AI 模型就绪状态查询接口
 *
 * @date: 2026-12-26 18:22:00
 * @author xiangqian
 */
@RestController
@RequestMapping("/ai")
@SaCheckLogin
@RequiredArgsConstructor
public class ScribeAiController {

    /**
     * 站内 AI 写作辅助服务
     */
    private final ScribeAiService aiService;

    /**
     * 查询站内 AI 模型与 L3 检索引擎就绪状态
     *
     * @return 状态映射
     */
    @GetMapping("/status")
    public R<Map<String, Object>> status() {
        return R.success(aiService.status());
    }

    /**
     * 触发一次站内 AI 写作辅助生成（自动融合 4 层作品记忆）
     *
     * @param req 生成请求体
     * @return 生成结果视图
     */
    @PostMapping("/generate")
    public R<AiGenerateResultVO> generate(@RequestBody @Valid AiGenerateRequest req) {
        return R.success(aiService.generate(req));
    }

    /**
     * 触发全书一致性与防吃书体检
     *
     * @param workId 作品ID
     * @return 体检报告视图
     */
    @PostMapping("/works/{workId}/consistency-check")
    public R<AiGenerateResultVO> checkConsistency(@PathVariable Long workId) {
        return R.success(aiService.checkConsistency(workId));
    }

    /**
     * 从指定章节正文一键提炼 L1 单章记忆卡与 L2 伏笔/角色状态
     *
     * @param workId        作品ID
     * @param chapterId     章节ID
     * @param applyToLedger 是否同步登记新伏笔并更新实体状态快照，默认 true
     * @return 提炼与落库结果视图
     */
    @PostMapping("/works/{workId}/chapters/{chapterId}/extract-memory")
    public R<ChapterMemoryExtractResultVO> extractChapterMemory(
            @PathVariable Long workId,
            @PathVariable Long chapterId,
            @RequestParam(defaultValue = "true") boolean applyToLedger) {
        return R.success(aiService.extractChapterMemory(workId, chapterId, applyToLedger));
    }
}
