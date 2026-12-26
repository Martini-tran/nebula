package com.nebula.scribe.service;

import com.nebula.scribe.dto.TimelineEventSaveRequest;
import com.nebula.scribe.dto.TimelineReorderRequest;
import com.nebula.scribe.vo.TimelineEventVO;

import java.util.List;

/**
 * 故事时间线事件服务接口
 * 1. 管理作品下按故事内发生顺序排列的时间线事件增删改查
 * 2. 支持按目标事件ID列表批量重排故事时间线顺序
 *
 * @date: 2026-12-26 17:19:00
 * @author xiangqian
 */
public interface ScribeTimelineService {

    /**
     * 查询作品下全部时间线事件（按故事内顺序）
     *
     * @param workId 作品ID
     * @return 时间线事件视图列表
     */
    List<TimelineEventVO> list(Long workId);

    /**
     * 新建时间线事件并追加至末尾
     *
     * @param workId 作品ID
     * @param req    事件保存请求体
     * @return 创建后的事件视图对象
     */
    TimelineEventVO create(Long workId, TimelineEventSaveRequest req);

    /**
     * 修改指定时间线事件（整表单覆盖）
     *
     * @param workId  作品ID
     * @param eventId 事件ID
     * @param req     事件保存请求体
     * @return 更新后的事件视图对象
     */
    TimelineEventVO update(Long workId, Long eventId, TimelineEventSaveRequest req);

    /**
     * 逻辑删除指定时间线事件
     *
     * @param workId  作品ID
     * @param eventId 事件ID
     */
    void delete(Long workId, Long eventId);

    /**
     * 按目标顺序重排作品下的全部时间线事件
     *
     * @param workId 作品ID
     * @param req    重排请求体（包含按目标顺序排列的事件ID列表）
     * @return 重排后的完整时间线事件视图列表
     */
    List<TimelineEventVO> reorder(Long workId, TimelineReorderRequest req);
}
