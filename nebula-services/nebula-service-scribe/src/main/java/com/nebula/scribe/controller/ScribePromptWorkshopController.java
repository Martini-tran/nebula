package com.nebula.scribe.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.nebula.common.core.domain.R;
import com.nebula.scribe.dto.PromptDistillRequest;
import com.nebula.scribe.dto.PromptFeedbackRequest;
import com.nebula.scribe.dto.PromptOptimizeRequest;
import com.nebula.scribe.dto.PromptWorkshopSaveRequest;
import com.nebula.scribe.service.ScribePromptWorkshopService;
import com.nebula.scribe.vo.PromptFeedbackVO;
import com.nebula.scribe.vo.PromptVersionVO;
import com.nebula.scribe.vo.PromptWorkshopItemVO;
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
 * 写作台提示词工坊控制器（路径前缀 {@code /prompts}）
 * 1. 提供提示词多维分类筛选、详情与版本历史查询、新建/草稿保存、一键发布或回滚能力
 * 2. 提供采纳/精修反馈上报、AI 自动归类打标、AI 基于反馈生成 {@code vNext} 优化候选版及好词提炼成模板接口
 *
 * @date: 2026-12-27 23:35:00
 * @author xiangqian
 */
@RestController
@RequestMapping("/prompts")
@SaCheckLogin
@RequiredArgsConstructor
public class ScribePromptWorkshopController {

    /**
     * 提示词工坊业务服务
     */
    private final ScribePromptWorkshopService workshopService;

    /**
     * 多维筛选查询提示词工坊列表与健康度概览
     *
     * @param stage       可选创作阶段过滤
     * @param style       可选题材画风过滤
     * @param modelFamily 可选适配模型过滤
     * @param status      可选状态过滤
     * @param keyword     可选关键词过滤
     * @return 列表与统计概览
     */
    @GetMapping
    public R<Map<String, Object>> list(@RequestParam(required = false) String stage,
                                       @RequestParam(required = false) String style,
                                       @RequestParam(required = false) String modelFamily,
                                       @RequestParam(required = false) String status,
                                       @RequestParam(required = false) String keyword) {
        return R.success(workshopService.listWorkshop(stage, style, modelFamily, status, keyword));
    }

    /**
     * 查询单条提示词完整详情（含版本历史与最近反馈流水）
     *
     * @param promptCode 提示词编码
     * @return 提示词详情视图
     */
    @GetMapping("/{promptCode}")
    public R<PromptWorkshopItemVO> detail(@PathVariable String promptCode) {
        return R.success(workshopService.detail(promptCode));
    }

    /**
     * 新建或保存提示词模板（支持 {@code saveAsDraft=true} 保存候选草稿）
     *
     * @param req 保存请求体
     * @return 更新后的提示词详情
     */
    @PostMapping
    public R<PromptWorkshopItemVO> save(@Valid @RequestBody PromptWorkshopSaveRequest req) {
        return R.success(workshopService.save(req));
    }

    /**
     * 发布草稿或回滚至指定历史版本
     *
     * @param promptCode 提示词编码
     * @param versionNo  目标版本号
     * @return 切换后的提示词详情
     */
    @PostMapping("/{promptCode}/versions/{versionNo}/activate")
    public R<PromptWorkshopItemVO> activateVersion(@PathVariable String promptCode,
                                                   @PathVariable Integer versionNo) {
        return R.success(workshopService.activateVersion(promptCode, versionNo));
    }

    /**
     * 记录提示词采纳、淘汰或精修改图缺陷反馈
     *
     * @param promptCode 提示词编码
     * @param req        反馈请求体
     * @return 新建的反馈记录视图
     */
    @PostMapping("/{promptCode}/feedback")
    public R<PromptFeedbackVO> recordFeedback(@PathVariable String promptCode,
                                              @Valid @RequestBody PromptFeedbackRequest req) {
        return R.success(workshopService.recordFeedback(promptCode, req));
    }

    /**
     * 调用 AI 自动分析并更新提示词多维分类与标签
     *
     * @param promptCode 提示词编码
     * @return 更新后的提示词详情
     */
    @PostMapping("/{promptCode}/classify")
    public R<PromptWorkshopItemVO> autoClassify(@PathVariable String promptCode) {
        return R.success(workshopService.autoClassify(promptCode));
    }

    /**
     * 调用 AI 结合历史反馈生成 {@code vNext} 优化候选草稿版
     *
     * @param promptCode 提示词编码
     * @param req        可选优化目标与补充说明
     * @return 新生成的草稿版本视图
     */
    @PostMapping("/{promptCode}/optimize")
    public R<PromptVersionVO> optimize(@PathVariable String promptCode,
                                       @RequestBody(required = false) PromptOptimizeRequest req) {
        return R.success(workshopService.optimizeWithAi(promptCode, req));
    }

    /**
     * 将优质实战提示词或精修指令一键提炼为参数化可复用模板
     *
     * @param req 提炼请求体
     * @return 提炼预览及可选落库结果
     */
    @PostMapping("/distill")
    public R<Map<String, Object>> distill(@Valid @RequestBody PromptDistillRequest req) {
        return R.success(workshopService.distillPrompt(req));
    }

    /**
     * 实时使用测试变量预览渲染提示词模板
     *
     * @param promptCode 提示词编码
     * @param variables  测试变量键值映射
     * @return 渲染文本与推荐负向词
     */
    @PostMapping("/{promptCode}/render")
    public R<Map<String, Object>> previewRender(@PathVariable String promptCode,
                                                @RequestBody(required = false) Map<String, Object> variables) {
        return R.success(workshopService.previewRender(promptCode, variables));
    }
}
