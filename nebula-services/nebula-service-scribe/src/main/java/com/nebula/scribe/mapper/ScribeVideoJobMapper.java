package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeVideoJob;
import org.apache.ibatis.annotations.Mapper;

/**
 * 异步视频生成任务表 Mapper
 * 1. 基于 MyBatis-Plus 提供 {@code scribe_video_job} 的持久层 CRUD 访问
 *
 * @date: 2026-12-31 19:55:00
 * @author xiangqian
 */
@Mapper
public interface ScribeVideoJobMapper extends BaseMapper<ScribeVideoJob> {
}
