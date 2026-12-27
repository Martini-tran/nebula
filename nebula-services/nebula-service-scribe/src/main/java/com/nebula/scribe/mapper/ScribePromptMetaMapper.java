package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribePromptMeta;
import org.apache.ibatis.annotations.Mapper;

/**
 * 写作台提示词分类与指标扩展表 Mapper 接口
 * 1. 提供 {@code scribe_prompt_meta} 表的单表 CRUD 与多维筛选查询能力
 *
 * @date: 2026-12-27 23:22:00
 * @author xiangqian
 */
@Mapper
public interface ScribePromptMetaMapper extends BaseMapper<ScribePromptMeta> {
}
