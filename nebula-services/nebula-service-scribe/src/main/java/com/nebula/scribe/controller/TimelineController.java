package com.nebula.scribe.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.nebula.common.core.domain.R;
import com.nebula.scribe.dto.TimelineEventSaveRequest;
import com.nebula.scribe.dto.TimelineReorderRequest;
import com.nebula.scribe.service.ScribeTimelineService;
import com.nebula.scribe.vo.TimelineEventVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 作者端故事时间线控制器
 * 1. 提供作品下故事编年事件的查询、新建、更新、删除与顺序重排接口
 * 2. 路由对齐前端 {@code /scribe/works/{workId}/timeline}
 *
 * @date: 2026-12-26 17:19:00
 * @author xiangqian
 */
@RestController
@RequestMapping("/works/{workId}/timeline")
@SaCheckLogin
@RequiredArgsConstructor
public class TimelineController {

    /**
     * 故事时间线业务服务
     */
    private final ScribeTimelineService timelineService;

    /**
     * 获取作品下的全部时间线事件（按故事内顺序）
     *
     * @param workId 作品ID
     * @return 时间线事件列表
     */
    @GetMapping
    public R<List<TimelineEventVO>> list(@PathVariable Long workId) {
        return R.success(timelineService.list(workId));
    }

    /**
     * 新建一条时间线事件
     *
     * @param workId 作品ID
     * @param req    事件保存请求体
     * @return 创建后的事件
     */
    @PostMapping
    public R<TimelineEventVO> create(@PathVariable Long workId,
                                     @RequestBody @Valid TimelineEventSaveRequest req) {
        return R.success(timelineService.create(workId, req));
    }

    /**
     * 更新指定时间线事件
     *
     * @param workId  作品ID
     * @param eventId 事件ID
     * @param req     事件保存请求体
     * @return 更新后的事件
     */
    @PutMapping("/{eventId}")
    public R<TimelineEventVO> update(@PathVariable Long workId,
                                     @PathVariable Long eventId,
                                     @RequestBody @Valid TimelineEventSaveRequest req) {
        return R.success(timelineService.update(workId, eventId, req));
    }

    /**
     * 删除指定时间线事件
     *
     * @param workId  作品ID
     * @param eventId 事件ID
     * @return 空成功响应
     */
    @DeleteMapping("/{eventId}")
    public R<Void> delete(@PathVariable Long workId, @PathVariable Long eventId) {
        timelineService.delete(workId, eventId);
        return R.success();
    }

    /**
     * 批量重排时间线事件顺序
     *
     * @param workId 作品ID
     * @param req    重排请求体
     * @return 重排后的完整时间线列表
     */
    @PutMapping("/reorder")
    public R<List<TimelineEventVO>> reorder(@PathVariable Long workId,
                                            @RequestBody @Valid TimelineReorderRequest req) {
        return R.success(timelineService.reorder(workId, req));
    }
}
