package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeTimelineEvent;
import org.apache.ibatis.annotations.Mapper;

/**
 * 写作台故事时间线事件 Mapper
 * 1. 提供 {@code scribe_timeline_event} 表的 MyBatis-Plus 基础数据访问能力
 *
 * @date: 2026-12-26 17:18:00
 * @author xiangqian
 */
@Mapper
public interface ScribeTimelineEventMapper extends BaseMapper<ScribeTimelineEvent> {
}
