package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeEntityState;
import org.apache.ibatis.annotations.Mapper;

/**
 * 人物与关键实体最新状态快照表数据访问接口
 * 1. 基于 MyBatis-Plus 提供 L2 实体状态快照的查询与持久化能力
 *
 * @date: 2026-12-26 18:05:00
 * @author xiangqian
 */
@Mapper
public interface ScribeEntityStateMapper extends BaseMapper<ScribeEntityState> {
}
