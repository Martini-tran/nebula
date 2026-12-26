package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeCharacterVoice;
import org.apache.ibatis.annotations.Mapper;

/**
 * 角色音色档案 Mapper
 * 1. 提供 {@code scribe_character_voice} 表的 MyBatis-Plus 基础数据访问能力
 *
 * @date: 2026-12-26 17:24:00
 * @author xiangqian
 */
@Mapper
public interface ScribeCharacterVoiceMapper extends BaseMapper<ScribeCharacterVoice> {
}
