package com.nebula.scribe.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 故事时间线事件响应视图对象
 * 1. 供故事编年轴、ECharts 故事线泳道图及分镜台剧情关联使用
 * 2. 字段命名与前端 {@code TimelineEvent} 严格一致
 *
 * @date: 2026-12-26 17:18:00
 * @author xiangqian
 */
@Data
public class TimelineEventVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 时间线事件主键ID
     */
    private Long id;

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 故事内时间标签
     */
    private String timeLabel;

    /**
     * 事件标题
     */
    private String title;

    /**
     * 事件经过与伏笔备忘
     */
    private String summary;

    /**
     * 所属故事线：main / sub / hidden / flashback
     */
    private String track;

    /**
     * 关联章节ID（可选）
     */
    private Long chapterId;

    /**
     * 涉及的设定条目ID列表（无关联时返回空列表）
     */
    private List<Long> loreIds;

    /**
     * 故事内排序值
     */
    private Integer sortOrder;

    /**
     * 最后更新时间
     */
    private LocalDateTime updateTime;
}
