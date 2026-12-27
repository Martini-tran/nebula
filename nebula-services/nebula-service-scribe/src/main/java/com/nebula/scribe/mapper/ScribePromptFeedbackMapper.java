package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribePromptFeedback;
import org.apache.ibatis.annotations.Mapper;

/**
 * 写作台提示词采纳与缺陷反馈表 Mapper 接口
 * 1. 提供 {@code scribe_prompt_feedback} 表的反馈写入与最近缺陷样本检索能力
 *
 * @date: 2026-12-27 23:22:00
 * @author xiangqian
 */
@Mapper
public interface ScribePromptFeedbackMapper extends BaseMapper<ScribePromptFeedback> {
}
