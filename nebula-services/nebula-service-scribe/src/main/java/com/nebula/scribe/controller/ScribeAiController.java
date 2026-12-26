package com.nebula.scribe.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.nebula.common.core.domain.R;
import com.nebula.scribe.dto.AiGenerateRequest;
import com.nebula.scribe.dto.ImageGenerateRequest;
import com.nebula.scribe.service.ScribeAiService;
import com.nebula.scribe.service.ScribeImageService;
import com.nebula.scribe.service.ScribePromptService;
import com.nebula.scribe.vo.AiGenerateResultVO;
import com.nebula.scribe.vo.ChapterMemoryExtractResultVO;
import com.nebula.scribe.vo.ImageGenerateResultVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 作者端 AI 写作辅助、章节记忆提炼与 AI 生图控制器
 * 1. 对齐前端 {@code ai.ts} 提供 {@code POST /ai/generate} 与 {@code POST /ai/works/{workId}/consistency-check}
 * 2. 提供章节正文一键提炼 L1/L2 记忆卡接口、共享 {@code ai_prompt} 模板查询及文生图/图生图统一接口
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
     * 站内 AI 生图服务
     */
    private final ScribeImageService imageService;

    /**
     * 写作台公共 AI 提示词模板服务
     */
    private final ScribePromptService promptService;

    /**
     * 查询写作台可用的公共 AI 提示词模板（合并 ai_prompt 表与内置默认模板）
     *
     * @param prefix  可选编码前缀（默认 scribe.）
     * @param keyword 可选关键词
     * @return 模板列表
     */
    @GetMapping("/prompts")
    public R<List<Map<String, Object>>> listPrompts(@RequestParam(required = false) String prefix,
                                                    @RequestParam(required = false) String keyword) {
        return R.success(promptService.listTemplates(prefix, keyword));
    }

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
     * 查询站内 AI 生图服务就绪状态与能力元数据
     *
     * @return 生图状态映射
     */
    @GetMapping("/images/status")
    public R<Map<String, Object>> imageStatus() {
        return R.success(imageService.status());
    }

    /**
     * 调用站内 AI 生图服务生成视觉定妆参考图或短剧分镜首帧
     *
     * @param req 生图请求体（支持文生图与参考图引导图生图）
     * @return 生图结果视图
     */
    @PostMapping("/images/generate")
    public R<ImageGenerateResultVO> generateImage(@RequestBody @Valid ImageGenerateRequest req) {
        return R.success(imageService.generate(req));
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
