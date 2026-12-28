package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 写作台制片技能新建或更新请求体（写入平台共享表 {@code ai_skill}）
 * 1. 限定写入 {@code SCRIBE_*} 编码前缀，避免越权修改后台其它业务模块的技能配置
 * 2. 支持配置 Markdown 指令正文、触发方式、绑定 MCP 工具清单与启停状态
 *
 * @date: 2026-12-28 12:00:00
 * @author xiangqian
 */
@Data
public class ScribeSkillSaveRequest {

    /**
     * 技能编码（必须以 {@code SCRIBE_} 开头，仅允许大写字母、数字、下划线或短横线）
     */
    @NotBlank(message = "技能编码不能为空")
    @Size(max = 64, message = "技能编码不能超过 64 字符")
    private String skillCode;

    /**
     * 技能中文名称
     */
    @NotBlank(message = "技能名称不能为空")
    @Size(max = 128, message = "技能名称不能超过 128 字符")
    private String name;

    /**
     * 技能简介与触发场景说明
     */
    @Size(max = 512, message = "技能描述不能超过 512 字符")
    private String description;

    /**
     * 技能指令正文（Markdown）
     */
    @NotBlank(message = "技能指令正文不能为空")
    private String instructions;

    /**
     * 触发方式：{@code AUTO} 或 {@code MANUAL}（默认 {@code MANUAL}）
     */
    private String triggerType;

    /**
     * 绑定的 MCP 工具编码列表
     */
    private List<String> toolCodes;

    /**
     * 绑定的 MCP 服务器编码列表（默认 {@code ["nebula-scribe"]}）
     */
    private List<String> mcpServerCodes;

    /**
     * 排序号（默认 100）
     */
    private Integer sortNo;

    /**
     * 状态：{@code 1}=启用，{@code 0}=停用（默认 1）
     */
    private Integer status;

    /**
     * 备注说明
     */
    @Size(max = 512, message = "备注不能超过 512 字符")
    private String remark;
}
