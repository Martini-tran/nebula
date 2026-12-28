package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeAiSkill;
import org.apache.ibatis.annotations.Mapper;

/**
 * 写作台共享 AI 技能表（{@code ai_skill}）Mapper 接口
 * 1. 基于 MyBatis-Plus 提供单表查询、新增与更新能力，与 {@code nebula-service-manager} 共享数据
 *
 * @date: 2026-12-28 12:00:00
 * @author xiangqian
 */
@Mapper
public interface ScribeAiSkillMapper extends BaseMapper<ScribeAiSkill> {
}
