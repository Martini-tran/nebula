package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeLoreRelation;
import org.apache.ibatis.annotations.Mapper;

/**
 * 写作台人物与设定关系边 Mapper
 * 1. 提供 {@code scribe_lore_relation} 表的 MyBatis-Plus 基础数据访问能力
 *
 * @date: 2026-12-26 17:18:00
 * @author xiangqian
 */
@Mapper
public interface ScribeLoreRelationMapper extends BaseMapper<ScribeLoreRelation> {
}
