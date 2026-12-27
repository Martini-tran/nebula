package com.nebula.scribe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nebula.scribe.dto.EpisodeShotStatsDTO;
import com.nebula.scribe.entity.ScribeStoryboardShot;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 短剧分镜镜头表数据访问接口
 * 1. 基于 MyBatis-Plus 提供分镜镜头单表 CRUD 与按集查询能力
 * 2. 提供按分镜集聚合镜头数与累计时长的轻量统计查询，避免扫描大字段 {@code takes}
 *
 * @date: 2026-12-26 17:32:00
 * @author xiangqian
 */
@Mapper
public interface ScribeStoryboardShotMapper extends BaseMapper<ScribeStoryboardShot> {

    /**
     * 按分镜集批量聚合镜头数与累计时长（不读取 {@code takes} 大字段）
     *
     * @param workId     作品ID
     * @param episodeIds 分镜集ID列表
     * @return 分镜集统计汇总列表
     */
    List<EpisodeShotStatsDTO> selectEpisodeStats(@Param("workId") Long workId,
                                                 @Param("episodeIds") List<Long> episodeIds);
}
