package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.system.entity.SysApiKey;
import org.apache.ibatis.annotations.Mapper;

/**
 * 写作台自助 API Key（SK）数据访问接口
 * 1. 基于 MyBatis-Plus 读写共享的 {@code sys_api_key} 表，与管理端及网关保持同一数据源
 *
 * @date: 2026-12-26 18:16:00
 * @author xiangqian
 */
@Mapper
public interface ScribeApiKeyMapper extends BaseMapper<SysApiKey> {
}
