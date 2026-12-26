package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeChapterMemory;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单章记忆卡表数据访问接口
 * 1. 基于 MyBatis-Plus 提供 L1 单章记忆卡的查询与持久化能力
 *
 * @date: 2026-12-26 18:05:00
 * @author xiangqian
 */
@Mapper
public interface ScribeChapterMemoryMapper extends BaseMapper<ScribeChapterMemory> {
}
