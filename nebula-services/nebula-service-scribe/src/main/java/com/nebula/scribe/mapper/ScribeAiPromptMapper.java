package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeAiPrompt;
import org.apache.ibatis.annotations.Mapper;

/**
 * 公共 AI 提示词表 Mapper（操作共享表 {@code ai_prompt}）
 * 1. 基于 MyBatis-Plus 提供按 {@code prompt_code} 查询、条件检索与写入能力
 *
 * @date: 2026-12-26 19:16:00
 * @author xiangqian
 */
@Mapper
public interface ScribeAiPromptMapper extends BaseMapper<ScribeAiPrompt> {
}
