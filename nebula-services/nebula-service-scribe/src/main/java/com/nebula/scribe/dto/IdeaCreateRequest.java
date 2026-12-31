package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 新建灵感请求对象
 * 1. 支持零摩擦捕获：仅 {@code content} 必填，其余分类、成熟度、标题、归属作品均可缺省
 *
 * @date: 2026-12-31 15:40:00
 * @author xiangqian
 */
@Data
public class IdeaCreateRequest {

    /**
     * 可选简短标题
     */
    @Size(max = 160, message = "标题不能超过 160 个字符")
    private String title;

    /**
     * 核心灵感正文
     */
    @NotBlank(message = "想法内容不能为空")
    @Size(max = 20000, message = "想法内容不能超过 20000 个字符")
    private String content;

    /**
     * 可选灵感类型（留空时服务端自动推断）：premise/plot/character/dialogue/world/memo
     */
    private String kind;

    /**
     * 可选成熟度（默认 seed）：seed/clue/scene/ready
     */
    private String maturity;

    /**
     * 可选归属作品ID（为空表示独立脑洞）
     */
    private Long workId;

    /**
     * 可选标签列表
     */
    private List<String> tags;

    /**
     * 是否置顶
     */
    private Boolean pinned;
}
