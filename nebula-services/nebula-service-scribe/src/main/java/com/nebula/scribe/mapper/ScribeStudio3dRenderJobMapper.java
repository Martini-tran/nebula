package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeStudio3dRenderJob;
import org.apache.ibatis.annotations.Mapper;

/**
 * 3D 渲染与出片任务表 Mapper
 * 1. 基于 MyBatis-Plus 提供 3D 渲染队列任务状态与产物清单的持久层访问能力
 *
 * @date: 2026-12-31 18:15:00
 * @author xiangqian
 */
@Mapper
public interface ScribeStudio3dRenderJobMapper extends BaseMapper<ScribeStudio3dRenderJob> {
}
