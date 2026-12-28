package com.nebula.scribe.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 写作台制片技能视图对象（映射共享表 {@code ai_skill}）
 * 1. 向前端「制片技能」页面与 MCP 只读资源返回完整的技能元信息、Markdown 规范正文与工具绑定清单
 *
 * @date: 2026-12-28 12:00:00
 * @author xiangqian
 */
@Data
public class ScribeSkillVO {

    /**
     * 数据库主键ID（仅内置未落库时为空）
     */
    private String id;

    /**
     * 技能唯一编码（如 {@code SCRIBE_DRAMA_PIPELINE}）
     */
    private String skillCode;

    /**
     * 标准 Agent Skill 短目录名（如 {@code scribe-drama-pipeline}）
     */
    private String slug;

    /**
     * 技能中文名称
     */
    private String name;

    /**
     * 技能简介与触发场景描述
     */
    private String description;

    /**
     * 技能规范正文（Markdown）
     */
    private String instructions;

    /**
     * 触发方式：{@code AUTO} / {@code MANUAL}
     */
    private String triggerType;

    /**
     * 绑定的 MCP 工具编码列表
     */
    private List<String> toolCodes;

    /**
     * 绑定的 MCP 服务器编码列表
     */
    private List<String> mcpServerCodes;

    /**
     * 排序号
     */
    private Integer sortNo;

    /**
     * 启用状态：{@code 1}=启用，{@code 0}=停用
     */
    private Integer status;

    /**
     * 备注说明（如所属阶段与质量闸门）
     */
    private String remark;

    /**
     * 数据来源：{@code database}（已落库 shared {@code ai_skill}）或 {@code builtin}（代码内置兜底）
     */
    private String source;

    /**
     * 是否允许在写作台编辑（{@code SCRIBE_*} 前缀为 true，其它后台技能只读展示）
     */
    private Boolean editable;

    /**
     * 最近更新时间
     */
    private LocalDateTime updateTime;
}
