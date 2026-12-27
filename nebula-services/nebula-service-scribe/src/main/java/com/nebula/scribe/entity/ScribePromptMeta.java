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
 * 写作台提示词多维分类与指标扩展实体（对应表 {@code scribe_prompt_meta}）
 * 1. 按 {@code prompt_code} 一对一扩展平台共享表 {@code ai_prompt}，补充创作阶段、画风、适配模型、负向词与标签
 * 2. 维护当前生效版本号及累计采纳/淘汰/精修计数，驱动提示词健康度看板与 AI 持续优化闭环
 *
 * @date: 2026-12-27 23:22:00
 * @author xiangqian
 */
@Data
@TableName("scribe_prompt_meta")
public class ScribePromptMeta implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 提示词编码（与 ai_prompt.prompt_code 唯一对应）
     */
    private String promptCode;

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
     * 作用域：platform / author / work
     */
    private String scope;

    /**
     * 归属作者用户ID（scope 为 author/work 时有值）
     */
    private Long ownerUserId;

    /**
     * 归属作品ID（scope 为 work 时有值）
     */
    private Long workId;

    /**
     * 分类标签 JSON 字符串数组，如 ["定妆","多视角","一致性"]
     */
    private String tags;

    /**
     * 生图或生视频场景的默认负向排除词
     */
    private String negativePrompt;

    /**
     * 模板状态：draft / active / archived
     */
    private String status;

    /**
     * 当前生效版本号（从 1 开始）
     */
    private Integer activeVersion;

    /**
     * 累计采纳/选定主图次数
     */
    private Integer adoptedCount;

    /**
     * 累计淘汰/重抽次数
     */
    private Integer rejectedCount;

    /**
     * 累计触发精修改图次数
     */
    private Integer refineCount;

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
