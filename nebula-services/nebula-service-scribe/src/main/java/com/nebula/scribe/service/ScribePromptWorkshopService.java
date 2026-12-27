package com.nebula.scribe.service;

import com.nebula.scribe.dto.PromptDistillRequest;
import com.nebula.scribe.dto.PromptFeedbackRequest;
import com.nebula.scribe.dto.PromptOptimizeRequest;
import com.nebula.scribe.dto.PromptWorkshopSaveRequest;
import com.nebula.scribe.vo.PromptFeedbackVO;
import com.nebula.scribe.vo.PromptVersionVO;
import com.nebula.scribe.vo.PromptWorkshopItemVO;

import java.util.Map;

/**
 * 写作台提示词工坊服务接口
 * 1. 提供多维分类筛选（阶段/画风/模型/状态）、不可变版本管理、草稿发布与一键回滚能力
 * 2. 提供采纳率与精修缺陷归因收集、AI 自动归类打标、AI 诊断生成 {@code vNext} 候选优化版及好词一键提炼模板能力
 *
 * @date: 2026-12-27 23:28:00
 * @author xiangqian
 */
public interface ScribePromptWorkshopService {

    /**
     * 按多维条件查询提示词工坊列表与健康度概览统计
     *
     * @param stage       可选创作阶段过滤
     * @param style       可选画风过滤
     * @param modelFamily 可选适配模型过滤
     * @param status      可选状态过滤
     * @param keyword     可选关键词过滤
     * @return 包含 {@code items} 与 {@code stats} 的聚合响应
     */
    Map<String, Object> listWorkshop(String stage,
                                     String style,
                                     String modelFamily,
                                     String status,
                                     String keyword);

    /**
     * 查询单条提示词完整详情（含分类元数据、全量版本历史与最近反馈流水）
     *
     * @param promptCode 提示词编码
     * @return 模板完整视图
     */
    PromptWorkshopItemVO detail(String promptCode);

    /**
     * 新建或保存提示词模板（自动创建递增不可变版本快照，支持仅存草稿不动线上生效版）
     *
     * @param req 保存请求体
     * @return 更新后的模板完整视图
     */
    PromptWorkshopItemVO save(PromptWorkshopSaveRequest req);

    /**
     * 将指定历史版本或待审草稿版本激活发布为线上生效版本（同步更新 {@code ai_prompt}）
     *
     * @param promptCode 提示词编码
     * @param versionNo  目标版本号
     * @return 切换后的模板完整视图
     */
    PromptWorkshopItemVO activateVersion(String promptCode, Integer versionNo);

    /**
     * 记录一次提示词采纳、淘汰或精修改图缺陷反馈并累计指标
     *
     * @param promptCode 提示词编码
     * @param req        反馈请求体
     * @return 新建的反馈记录视图
     */
    PromptFeedbackVO recordFeedback(String promptCode, PromptFeedbackRequest req);

    /**
     * 调用 AI（无模型时自动规则降级）对指定提示词执行自动归类、打标与变量提取
     *
     * @param promptCode 提示词编码
     * @return 更新后的模板完整视图
     */
    PromptWorkshopItemVO autoClassify(String promptCode);

    /**
     * 综合当前模板与历史精修缺陷样本，调用 AI 生成 {@code vNext} 候选优化草稿版本（不静默覆盖线上版）
     *
     * @param promptCode 提示词编码
     * @param req        优化目标与补充说明
     * @return 新生成的候选草稿版本视图
     */
    PromptVersionVO optimizeWithAi(String promptCode, PromptOptimizeRequest req);

    /**
     * 将一段具体成功的提示词或精修指令提炼为带 {@code {{变量名}}} 占位符的可复用模板
     *
     * @param req 提炼请求体
     * @return 提炼预览结果及可选落库后的模板信息
     */
    Map<String, Object> distillPrompt(PromptDistillRequest req);

    /**
     * 使用测试变量实时预览渲染指定提示词模板
     *
     * @param promptCode 提示词编码
     * @param variables  测试变量映射
     * @return 含 {@code renderedContent} 与 {@code negativePrompt} 的预览结果
     */
    Map<String, Object> previewRender(String promptCode, Map<String, Object> variables);
}
