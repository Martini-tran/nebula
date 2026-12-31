package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeStudio3dShot;
import org.apache.ibatis.annotations.Mapper;

/**
 * 3D 场景镜头编排表 Mapper
 * 1. 基于 MyBatis-Plus 提供 3D 镜头帧区间与关联分镜映射的持久层访问能力
 *
 * @date: 2026-12-31 18:15:00
 * @author xiangqian
 */
@Mapper
public interface ScribeStudio3dShotMapper extends BaseMapper<ScribeStudio3dShot> {
}
