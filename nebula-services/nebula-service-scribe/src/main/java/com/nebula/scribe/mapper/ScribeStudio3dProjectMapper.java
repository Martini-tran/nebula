package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeStudio3dProject;
import org.apache.ibatis.annotations.Mapper;

/**
 * 3D 场景工程主表 Mapper
 * 1. 基于 MyBatis-Plus 提供 3D 场景工程的基础增删改查能力
 *
 * @date: 2026-12-31 18:15:00
 * @author xiangqian
 */
@Mapper
public interface ScribeStudio3dProjectMapper extends BaseMapper<ScribeStudio3dProject> {
}
