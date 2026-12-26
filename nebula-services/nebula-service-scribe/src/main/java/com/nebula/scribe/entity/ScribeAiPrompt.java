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
 * 公共 AI 提示词表实体（对应平台共享表 {@code ai_prompt}）
 * 1. 与 {@code nebula-service-manager} 后台提示词管理共用同一张表，按 {@code prompt_code} 全局唯一检索
 * 2. 供写作台站内 AI、生图拼装及 MCP（如 Codex）动态读取、渲染和沉淀提示词模板
 *
 * @date: 2026-12-26 19:16:00
 * @author xiangqian
 */
@Data
@TableName("ai_prompt")
public class ScribeAiPrompt implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 提示词主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 提示词编码（全局唯一，写作台约定使用 {@code scribe.*} 前缀）
     */
    private String promptCode;

    /**
     * 提示词中文名称
     */
    private String name;

    /**
     * 消息角色：system / user / assistant
     */
    private String role;

    /**
     * 提示词正文模板（支持 {@code {{变量名}}} 占位符）
     */
    private String content;

    /**
     * 变量声明 JSON 数组字符串，如 [{"name":"subject","type":"string","required":true,"description":"主体"}]
     */
    private String variables;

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
