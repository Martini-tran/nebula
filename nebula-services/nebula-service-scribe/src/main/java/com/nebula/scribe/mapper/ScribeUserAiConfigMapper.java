package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeUserAiConfig;
import org.apache.ibatis.annotations.Mapper;

/**
 * 写作台作者级 AI 与对象存储配置数据访问接口
 * 1. 基于 MyBatis-Plus 提供按作者唯一配置行的增删改查能力
 *
 * @date: 2026-12-27 19:32:00
 * @author xiangqian
 */
@Mapper
public interface ScribeUserAiConfigMapper extends BaseMapper<ScribeUserAiConfig> {
}
