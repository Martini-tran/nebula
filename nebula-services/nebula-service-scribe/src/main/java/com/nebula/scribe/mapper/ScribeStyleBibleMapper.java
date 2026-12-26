package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeStyleBible;
import org.apache.ibatis.annotations.Mapper;

/**
 * 全剧画风圣经 Mapper
 * 1. 提供 {@code scribe_style_bible} 表的 MyBatis-Plus 基础数据访问能力
 *
 * @date: 2026-12-26 17:24:00
 * @author xiangqian
 */
@Mapper
public interface ScribeStyleBibleMapper extends BaseMapper<ScribeStyleBible> {
}
