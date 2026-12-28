package com.nebula.scribe.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 公共 AI 技能表实体（对应平台共享表 {@code ai_skill}）
 * 1. 与 {@code nebula-service-manager} 后台「智能体 → 技能」共用同一张表，按 {@code skill_code} 全局唯一检索与双向实时同步
 * 2. 供短剧制片工作台前台管理、外部 AI 客户端（Codex / Claude Code / Cursor）与 MCP 只读资源实时读取制片规范
 *
 * @date: 2026-12-28 12:00:00
 * @author xiangqian
 */
@Data
@TableName("ai_skill")
public class ScribeAiSkill implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 技能主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 技能编码（全局唯一，写作台约定使用 {@code SCRIBE_*} 前缀）
     */
    private String skillCode;

    /**
     * 技能中文名称
     */
    private String name;

    /**
     * 技能简要描述与触发说明
     */
    private String description;

    /**
     * 技能指令正文（Markdown 格式，支持 {@code {{变量名}}} 占位符）
     */
    private String instructions;

    /**
     * 触发方式：{@code AUTO} 常驻自动装载 / {@code MANUAL} 显式引用装载
     */
    private String triggerType;

    /**
     * 绑定的工具编码 JSON 数组字符串（如 {@code ["get_episode_pack","select_shot_take"]}）
     */
    private String toolCodes;

    /**
     * 绑定的 MCP 服务器编码 JSON 数组字符串（如 {@code ["nebula-scribe"]}）
     */
    private String mcpServerCodes;

    /**
     * 排序号（升序展示，决定多技能注入顺序）
     */
    private Integer sortNo;

    /**
     * 启用状态：{@code 0}=停用，{@code 1}=启用
     */
    private Integer status;

    /**
     * 备注说明
     */
    private String remark;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
