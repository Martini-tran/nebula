package com.nebula.scribe.service;

import com.nebula.scribe.dto.EpisodeDistributionSaveRequest;
import com.nebula.scribe.dto.WorkDistributionConfigSaveRequest;
import com.nebula.scribe.vo.EpisodeDistributionVO;
import com.nebula.scribe.vo.WorkDistributionConfigVO;

import java.util.List;

/**
 * 剧集生命周期与多平台发行管理服务接口
 * 1. 维护作品级发行总配置（目标平台矩阵、变现模式、免费试看集数与备案宣发信息）
 * 2. 维护单集制片阶段、付费属性、竖版封面及各平台审核/排期/复盘记录
 *
 * @date: 2026-12-26 17:38:00
 * @author xiangqian
 */
public interface ScribeDistributionService {

    /**
     * 查询作品级短剧发行总配置（未保存过时返回默认兜底配置）
     *
     * @param workId 作品ID
     * @return 作品级发行总配置视图
     */
    WorkDistributionConfigVO getConfig(Long workId);

    /**
     * 保存作品级短剧发行总配置（存在则更新，不存在则创建）
     *
     * @param workId 作品ID
     * @param req    发行总配置请求体
     * @return 保存后的发行总配置视图
     */
    WorkDistributionConfigVO saveConfig(Long workId, WorkDistributionConfigSaveRequest req);

    /**
     * 查询作品下全部单集的制片与多平台发行记录
     *
     * @param workId 作品ID
     * @return 单集发行元数据列表
     */
    List<EpisodeDistributionVO> listEpisodeDistributions(Long workId);

    /**
     * 保存单集的制片阶段、解锁策略、封面文案及各平台发布记录
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     * @param req       单集发行保存请求体
     * @return 保存后的单集发行元数据视图
     */
    EpisodeDistributionVO saveEpisodeDistribution(Long workId,
                                                  Long episodeId,
                                                  EpisodeDistributionSaveRequest req);
}
