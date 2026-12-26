package com.nebula.scribe.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.nebula.common.core.domain.R;
import com.nebula.scribe.dto.EpisodeDistributionSaveRequest;
import com.nebula.scribe.dto.WorkDistributionConfigSaveRequest;
import com.nebula.scribe.service.ScribeDistributionService;
import com.nebula.scribe.vo.EpisodeDistributionVO;
import com.nebula.scribe.vo.WorkDistributionConfigVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 作者端剧集生命周期与多平台发行控制器
 * 1. 提供作品级发行总配置读写接口（平台矩阵、变现模式、免费试看与备案宣发）
 * 2. 提供单集制片阶段、商业化卡点与多平台发布复盘矩阵读写接口，路由与前端 {@code episode.ts} 对齐
 *
 * @date: 2026-12-26 17:38:00
 * @author xiangqian
 */
@RestController
@RequestMapping("/works/{workId}")
@SaCheckLogin
@RequiredArgsConstructor
public class EpisodeDistributionController {

    /**
     * 剧集发行管理业务服务
     */
    private final ScribeDistributionService distributionService;

    /**
     * 获取作品级短剧发行总配置
     *
     * @param workId 作品ID
     * @return 发行总配置视图
     */
    @GetMapping("/distribution-config")
    public R<WorkDistributionConfigVO> getConfig(@PathVariable Long workId) {
        return R.success(distributionService.getConfig(workId));
    }

    /**
     * 保存作品级短剧发行总配置
     *
     * @param workId 作品ID
     * @param req    发行总配置请求体
     * @return 保存后的发行总配置视图
     */
    @PutMapping("/distribution-config")
    public R<WorkDistributionConfigVO> saveConfig(@PathVariable Long workId,
                                                  @RequestBody @Valid WorkDistributionConfigSaveRequest req) {
        return R.success(distributionService.saveConfig(workId, req));
    }

    /**
     * 获取作品下全部单集的制片进度与多平台发行记录
     *
     * @param workId 作品ID
     * @return 单集发行元数据列表
     */
    @GetMapping("/episodes/distribution")
    public R<List<EpisodeDistributionVO>> listEpisodeDistributions(@PathVariable Long workId) {
        return R.success(distributionService.listEpisodeDistributions(workId));
    }

    /**
     * 保存指定单集的制片阶段、解锁策略、竖版封面及各平台发布记录
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     * @param req       单集发行保存请求体
     * @return 保存后的单集发行元数据视图
     */
    @PutMapping("/episodes/{episodeId}/distribution")
    public R<EpisodeDistributionVO> saveEpisodeDistribution(@PathVariable Long workId,
                                                            @PathVariable Long episodeId,
                                                            @RequestBody @Valid EpisodeDistributionSaveRequest req) {
        return R.success(distributionService.saveEpisodeDistribution(workId, episodeId, req));
    }
}
