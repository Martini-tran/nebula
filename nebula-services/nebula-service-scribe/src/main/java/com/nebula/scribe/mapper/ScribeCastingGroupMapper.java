package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeCastingGroup;
import org.apache.ibatis.annotations.Mapper;

/**
 * 视觉定妆图集组 Mapper
 * 1. 提供 {@code scribe_casting_group} 表的 MyBatis-Plus 基础数据访问能力
 *
 * @date: 2026-12-26 17:24:00
 * @author xiangqian
 */
@Mapper
public interface ScribeCastingGroupMapper extends BaseMapper<ScribeCastingGroup> {
}
