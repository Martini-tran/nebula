package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribePromptVersion;
import org.apache.ibatis.annotations.Mapper;

/**
 * 写作台提示词不可变版本历史表 Mapper 接口
 * 1. 提供 {@code scribe_prompt_version} 表的版本快照落库、状态切换与历史倒序查询能力
 *
 * @date: 2026-12-27 23:22:00
 * @author xiangqian
 */
@Mapper
public interface ScribePromptVersionMapper extends BaseMapper<ScribePromptVersion> {
}
