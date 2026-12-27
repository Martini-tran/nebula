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
 * 写作台提示词不可变版本快照实体（对应表 {@code scribe_prompt_version}）
 * 1. 每次人工编辑、MCP 写入、AI 自动优化或回滚均落一条递增版本快照，支持任意版本 Diff 与一键回滚
 * 2. AI 优化产出的候选版本默认落为 {@code draft}，经人工审核或 A/B 对比确认后才切换为 {@code active}
 *
 * @date: 2026-12-27 23:22:00
 * @author xiangqian
 */
@Data
@TableName("scribe_prompt_version")
public class ScribePromptVersion implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 提示词编码
     */
    private String promptCode;

    /**
     * 递增版本号（1, 2, 3...）
     */
    private Integer versionNo;

    /**
     * 提示词中文名称快照
     */
    private String name;

    /**
     * 消息角色：system / user / assistant
     */
    private String role;

    /**
     * 提示词正文模板快照
     */
    private String content;

    /**
     * 推荐负向词快照
     */
    private String negativePrompt;

    /**
     * 变量声明 JSON 数组快照
     */
    private String variables;

    /**
     * 备注说明快照
     */
    private String remark;

    /**
     * 版本变更日志或 AI 优化说明
     */
    private String changeLog;

    /**
     * 版本来源：manual / mcp / ai_optimize / rollback / distill
     */
    private String origin;

    /**
     * 版本状态：draft（待审候选）/ active（当前生效）/ archived（历史归档）
     */
    private String status;

    /**
     * 操作人用户ID
     */
    private Long operatorId;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
