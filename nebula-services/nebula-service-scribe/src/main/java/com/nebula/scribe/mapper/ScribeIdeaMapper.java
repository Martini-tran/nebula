package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeIdea;
import org.apache.ibatis.annotations.Mapper;

/**
 * 写作台灵感池持久化映射接口
 * 1. 提供 {@code scribe_idea} 表的标准 MyBatis-Plus 增删改查能力
 *
 * @date: 2026-12-31 15:38:00
 * @author xiangqian
 */
@Mapper
public interface ScribeIdeaMapper extends BaseMapper<ScribeIdea> {
}
