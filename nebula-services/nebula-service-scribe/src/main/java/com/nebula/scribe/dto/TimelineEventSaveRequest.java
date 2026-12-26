package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 新建或修改故事时间线事件请求体
 * 1. 承载时间标签、事件标题、经过备忘、故事线分类、关联章节及涉及设定ID列表
 * 2. 与前端 {@code TimelineEventSaveRequest} 字段保持一致
 *
 * @date: 2026-12-26 17:18:00
 * @author xiangqian
 */
@Data
public class TimelineEventSaveRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 故事内时间标签（自由文本，如「三年前 · 霜降夜」）
     */
    @NotBlank(message = "故事内时间不能为空")
    @Size(max = 80, message = "故事内时间不能超过80个字符")
    private String timeLabel;

    /**
     * 事件标题
     */
    @NotBlank(message = "事件标题不能为空")
    @Size(max = 120, message = "事件标题不能超过120个字符")
    private String title;

    /**
     * 事件经过、因果或伏笔备忘（可选）
     */
    @Size(max = 1000, message = "事件经过不能超过1000个字符")
    private String summary;

    /**
     * 所属故事线：main / sub / hidden / flashback
     */
    @NotBlank(message = "所属故事线不能为空")
    private String track;

    /**
     * 关联章节ID（可选，传入时需属于当前作品）
     */
    private Long chapterId;

    /**
     * 涉及的设定条目ID列表（可选）
     */
    private List<Long> loreIds;
}
