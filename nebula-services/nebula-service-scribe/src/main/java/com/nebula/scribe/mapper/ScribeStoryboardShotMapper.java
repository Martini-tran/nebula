package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeStoryboardShot;
import org.apache.ibatis.annotations.Mapper;

/**
 * 短剧分镜镜头表数据访问接口
 * 1. 基于 MyBatis-Plus 提供分镜镜头单表 CRUD 与按集查询能力
 *
 * @date: 2026-12-26 17:32:00
 * @author xiangqian
 */
@Mapper
public interface ScribeStoryboardShotMapper extends BaseMapper<ScribeStoryboardShot> {
}
