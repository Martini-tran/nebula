package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 记录灵感转正沉淀请求对象
 * 1. 在前端或外部 Agent 完成建书/存设定/记伏笔/建大纲章后，回写转正去向并自动标记为已采用
 *
 * @date: 2026-12-31 15:40:00
 * @author xiangqian
 */
@Data
public class IdeaPromotionRecordRequest {

    /**
     * 转正目标类型：work/lore/foreshadowing/chapter
     */
    @NotBlank(message = "目标类型不能为空")
    private String targetType;

    /**
     * 转正生成的目标实体ID
     */
    @NotBlank(message = "目标ID不能为空")
    private String targetId;

    /**
     * 转正生成的目标展示标题
     */
    @NotBlank(message = "目标名称不能为空")
    @Size(max = 160, message = "目标名称不能超过 160 个字符")
    private String targetLabel;

    /**
     * 目标所属作品ID（可为空）
     */
    private Long workId;

    /**
     * 目标所属作品名称（可为空）
     */
    private String workTitle;
}
