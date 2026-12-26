package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeWritingStyle;
import org.apache.ibatis.annotations.Mapper;

/**
 * 作品文风与硬规则记忆表数据访问接口
 * 1. 基于 MyBatis-Plus 提供作品级 L0 文风规则查询与持久化能力
 *
 * @date: 2026-12-26 18:05:00
 * @author xiangqian
 */
@Mapper
public interface ScribeWritingStyleMapper extends BaseMapper<ScribeWritingStyle> {
}
