package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 提示词工坊新建或保存模板请求体
 * 1. 支持同时维护共享表 {@code ai_prompt} 正文与 {@code scribe_prompt_meta} 多维分类标签
 * 2. 支持通过 {@code saveAsDraft=true} 保存为候选草稿版本，避免未经验证直接覆盖线上生效提示词
 *
 * @date: 2026-12-27 23:25:00
 * @author xiangqian
 */
@Data
public class PromptWorkshopSaveRequest {

    /**
     * 提示词编码（须以 {@code scribe.} 开头，不超过 64 字符）
     */
    @NotBlank(message = "提示词编码不能为空")
    @Size(max = 64, message = "提示词编码不能超过 64 字符")
    private String promptCode;

    /**
     * 提示词中文展示名称
     */
    @Size(max = 128, message = "提示词名称不能超过 128 字符")
    private String name;

    /**
     * 消息角色：system / user / assistant（默认 user）
     */
    private String role;

    /**
     * 提示词正文模板（支持 {@code {{变量名}}} 占位符）
     */
    @NotBlank(message = "提示词正文不能为空")
    private String content;

    /**
     * 生图或生视频场景的默认负向排除词
     */
    private String negativePrompt;

    /**
     * 变量声明数组（每项含 name/type/required/description）
     */
    private List<Map<String, Object>> variables;

    /**
     * 备注与适用场景说明
     */
    @Size(max = 512, message = "备注不能超过 512 字符")
    private String remark;

    /**
     * 创作阶段：writing / casting / storyboard / video / review / cover / memory / general
     */
    private String stage;

    /**
     * 适配题材画风：general / cinematic_ancient / modern_urban / cyber_noir / anime / realistic
     */
    private String style;

    /**
     * 适配模型家族：general / llm / gemini_image / flux / kling / seedance
     */
    private String modelFamily;

    /**
     * 作用域：platform / author / work（默认 platform）
     */
    private String scope;

    /**
     * 关联作品ID（scope 为 work 时传入）
     */
    private Long workId;

    /**
     * 分类标签列表
     */
    private List<String> tags;

    /**
     * 模板状态：draft / active / archived（留空默认 active）
     */
    private String status;

    /**
     * 本次修改变更日志
     */
    @Size(max = 512, message = "变更日志不能超过 512 字符")
    private String changeLog;

    /**
     * 来源标记：manual / mcp / ai_optimize / distill（默认 manual）
     */
    private String origin;

    /**
     * 是否仅保存为候选草稿版本（true 时不动线上生效正文，待确认发布后再切流）
     */
    private Boolean saveAsDraft;
}
