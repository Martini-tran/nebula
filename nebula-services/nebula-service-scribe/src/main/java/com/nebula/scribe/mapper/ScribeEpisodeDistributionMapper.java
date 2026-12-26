package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeEpisodeDistribution;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单集制片与多平台发行记录表数据访问接口
 * 1. 基于 MyBatis-Plus 提供单集制片状态与平台发布记录的查询与持久化能力
 *
 * @date: 2026-12-26 17:32:00
 * @author xiangqian
 */
@Mapper
public interface ScribeEpisodeDistributionMapper extends BaseMapper<ScribeEpisodeDistribution> {
}
