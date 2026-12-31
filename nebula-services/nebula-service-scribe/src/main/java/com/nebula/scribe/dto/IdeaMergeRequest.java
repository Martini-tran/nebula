package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 灵感碰撞合并请求对象
 * 1. 将 2 条及以上零散灵感融合成一条更高成熟度的新想法
 * 2. 支持配置是否自动归档来源碎片灵感
 *
 * @date: 2026-12-31 15:40:00
 * @author xiangqian
 */
@Data
public class IdeaMergeRequest {

    /**
     * 参与碰撞的来源灵感ID列表（至少 2 条）
     */
    @NotEmpty(message = "至少选择两条灵感进行碰撞合并")
    private List<Long> sourceIds;

    /**
     * 合并后新想法标题
     */
    @Size(max = 160, message = "标题不能超过 160 个字符")
    private String title;

    /**
     * 合并后新想法正文
     */
    @NotBlank(message = "合并后的想法正文不能为空")
    @Size(max = 20000, message = "想法内容不能超过 20000 个字符")
    private String content;

    /**
     * 新想法类型：premise/plot/character/dialogue/world/memo
     */
    private String kind;

    /**
     * 新想法目标成熟度（默认 scene）：seed/clue/scene/ready
     */
    private String maturity;

    /**
     * 可选归属作品ID
     */
    private Long workId;

    /**
     * 合并后是否自动归档来源碎片灵感（默认 true）
     */
    private Boolean archiveSources;
}
