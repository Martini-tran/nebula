package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeDistributionConfig;
import org.apache.ibatis.annotations.Mapper;

/**
 * 作品短剧发行总配置表数据访问接口
 * 1. 基于 MyBatis-Plus 提供作品级发行配置的查询与持久化能力
 *
 * @date: 2026-12-26 17:32:00
 * @author xiangqian
 */
@Mapper
public interface ScribeDistributionConfigMapper extends BaseMapper<ScribeDistributionConfig> {
}
