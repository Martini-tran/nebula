package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeStoryboardEpisode;
import org.apache.ibatis.annotations.Mapper;

/**
 * 短剧分镜集表数据访问接口
 * 1. 基于 MyBatis-Plus 提供分镜集单表 CRUD 与条件查询能力
 *
 * @date: 2026-12-26 17:32:00
 * @author xiangqian
 */
@Mapper
public interface ScribeStoryboardEpisodeMapper extends BaseMapper<ScribeStoryboardEpisode> {
}
