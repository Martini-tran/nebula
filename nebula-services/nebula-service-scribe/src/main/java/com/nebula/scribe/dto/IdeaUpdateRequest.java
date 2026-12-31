package com.nebula.scribe.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 更新灵感局部修改请求对象
 * 1. 仅更新非空字段；如需清空归属作品改为独立脑洞，将 {@code clearWorkId} 设为 {@code true}
 * 2. 如需清空标题，传入空字符串即可置空
 *
 * @date: 2026-12-31 15:40:00
 * @author xiangqian
 */
@Data
public class IdeaUpdateRequest {

    /**
     * 标题（传空串清空，传 null 不修改）
     */
    @Size(max = 160, message = "标题不能超过 160 个字符")
    private String title;

    /**
     * 核心灵感正文
     */
    @Size(max = 20000, message = "想法内容不能超过 20000 个字符")
    private String content;

    /**
     * 灵感类型：premise/plot/character/dialogue/world/memo
     */
    private String kind;

    /**
     * 四级成熟度：seed/clue/scene/ready
     */
    private String maturity;

    /**
     * 生命周期状态：active/used/archived
     */
    private String status;

    /**
     * 归属作品ID
     */
    private Long workId;

    /**
     * 是否显式解除作品绑定并设为独立脑洞
     */
    private Boolean clearWorkId;

    /**
     * 标签列表（传入非 null 时整体替换）
     */
    private List<String> tags;

    /**
     * 是否置顶
     */
    private Boolean pinned;
}
