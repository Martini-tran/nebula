package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeForeshadowing;
import org.apache.ibatis.annotations.Mapper;

/**
 * 伏笔追踪账本表数据访问接口
 * 1. 基于 MyBatis-Plus 提供 L2 伏笔账本的增删改查能力
 *
 * @date: 2026-12-26 18:05:00
 * @author xiangqian
 */
@Mapper
public interface ScribeForeshadowingMapper extends BaseMapper<ScribeForeshadowing> {
}
