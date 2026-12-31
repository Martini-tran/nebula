package com.nebula.scribe.vo;

import com.nebula.scribe.dto.IdeaNoteDTO;
import com.nebula.scribe.dto.IdeaPromotionDTO;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 灵感池条目响应视图
 * 1. 汇总灵感核心正文、四级成熟度、归属作品名称、标签、孵化记录及转正沉淀历史
 *
 * @date: 2026-12-31 15:40:00
 * @author xiangqian
 */
@Data
public class IdeaVO {

    /**
     * 灵感主键ID
     */
    private Long id;

    /**
     * 可选归属作品ID（为空表示独立脑洞）
     */
    private Long workId;

    /**
     * 归属作品标题（未绑定作品时为空）
     */
    private String workTitle;

    /**
     * 可选简短标题
     */
    private String title;

    /**
     * 核心灵感正文
     */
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
     * 标签列表
     */
    private List<String> tags;

    /**
     * 是否置顶
     */
    private Boolean pinned;

    /**
     * 孵化追记与 AI 追问列表
     */
    private List<IdeaNoteDTO> notes;

    /**
     * 转正沉淀记录列表
     */
    private List<IdeaPromotionDTO> promotions;

    /**
     * 碰撞合并来源灵感 ID 列表
     */
    private List<Long> mergedFromIds;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 最近更新时间
     */
    private LocalDateTime updateTime;
}
