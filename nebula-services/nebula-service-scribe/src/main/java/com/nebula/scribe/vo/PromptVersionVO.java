package com.nebula.scribe.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 提示词版本快照视图对象
 * 1. 供前端展示版本时间线、双版本 Diff 对比与一键发布/回滚
 *
 * @date: 2026-12-27 23:28:00
 * @author xiangqian
 */
@Data
public class PromptVersionVO {

    /**
     * 快照主键ID
     */
    private String id;

    /**
     * 提示词编码
     */
    private String promptCode;

    /**
     * 版本号（1, 2, 3...）
     */
    private Integer versionNo;

    /**
     * 名称快照
     */
    private String name;

    /**
     * 角色快照
     */
    private String role;

    /**
     * 提示词正文快照
     */
    private String content;

    /**
     * 负向词快照
     */
    private String negativePrompt;

    /**
     * 变量声明快照
     */
    private List<Map<String, Object>> variables;

    /**
     * 备注快照
     */
    private String remark;

    /**
     * 变更日志或 AI 优化说明
     */
    private String changeLog;

    /**
     * 版本来源：manual / mcp / ai_optimize / rollback / distill
     */
    private String origin;

    /**
     * 版本状态：draft / active / archived
     */
    private String status;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;
}
