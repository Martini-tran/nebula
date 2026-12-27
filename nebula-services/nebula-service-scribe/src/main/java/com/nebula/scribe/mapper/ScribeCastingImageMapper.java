package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.entity.ScribeCastingImage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 定妆组内参考图 Mapper
 * 1. 提供 {@code scribe_casting_image} 表的 MyBatis-Plus 基础数据访问能力
 * 2. 提供不回传 MB 级 DataURI 大字段的轻量摘要查询，加速定妆与分镜列表接口响应
 *
 * @date: 2026-12-26 17:24:00
 * @author xiangqian
 */
@Mapper
public interface ScribeCastingImageMapper extends BaseMapper<ScribeCastingImage> {

    /**
     * 按定妆组批量查询参考图轻量元数据（对 DataURI 行在数据库侧置空 url，避免公网拖回 MB 级 Base64）
     *
     * @param workId   作品ID
     * @param groupIds 定妆图集组ID列表
     * @return 按 sort_order 与 id 升序排列的参考图轻量实体列表
     */
    List<ScribeCastingImage> selectSummaryByGroupIds(@Param("workId") Long workId,
                                                     @Param("groupIds") List<Long> groupIds);
}
