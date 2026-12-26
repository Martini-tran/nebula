package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 故事时间线事件重排请求体
 * 1. 接收按目标故事内发生顺序排列的事件ID列表
 * 2. 供服务端按 1000 间隔重新分配排序值
 *
 * @date: 2026-12-26 17:18:00
 * @author xiangqian
 */
@Data
public class TimelineReorderRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 按期望顺序排列的时间线事件ID列表
     */
    @NotEmpty(message = "事件ID列表不能为空")
    private List<Long> eventIds;
}
