package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 好词一键提炼为可复用模板请求体
 * 1. 将一次成功的生图/精修/写作具体提示词抽象为带 {@code {{变量名}}} 占位符的标准化模板
 * 2. 支持仅返回提炼预览，或直接落库为草稿版本纳入提示词工坊
 *
 * @date: 2026-12-27 23:25:00
 * @author xiangqian
 */
@Data
public class PromptDistillRequest {

    /**
     * 原始具体提示词正文（如某次抽卡惊艳的分镜首帧 Prompt）
     */
    @NotBlank(message = "待提炼的原始提示词不能为空")
    private String rawPrompt;

    /**
     * 可选：本次成功的精修指令或经验总结
     */
    @Size(max = 500, message = "补充经验不能超过 500 字符")
    private String instruction;

    /**
     * 可选：期望生成的提示词编码（须以 {@code scribe.} 开头；留空由系统自动建议）
     */
    @Size(max = 64, message = "提示词编码不能超过 64 字符")
    private String targetPromptCode;

    /**
     * 可选：期望中文名称
     */
    @Size(max = 128, message = "模板名称不能超过 128 字符")
    private String targetName;

    /**
     * 可选：指定创作阶段
     */
    private String stage;

    /**
     * 可选：指定画风
     */
    private String style;

    /**
     * 可选：指定适配模型家族
     */
    private String modelFamily;

    /**
     * 是否直接保存为草稿模板（默认 false 仅返回提炼结果预览）
     */
    private Boolean saveAsDraft;
}
