package com.nebula.scribe.service;

import com.nebula.scribe.dto.StoryboardEpisodeSaveRequest;
import com.nebula.scribe.dto.StoryboardEpisodeUpdateRequest;
import com.nebula.scribe.dto.StoryboardShotsSaveRequest;
import com.nebula.scribe.vo.StoryboardEpisodeVO;

import java.util.List;

/**
 * 短剧分镜台业务服务接口
 * 1. 管理作品下的短剧分镜集（单集创建、修改、删除与带镜头查询）
 * 2. 提供整集分镜镜头的原子增量保存、顺序重排与抽卡版本池持久化能力
 *
 * @date: 2026-12-26 17:38:00
 * @author xiangqian
 */
public interface ScribeStoryboardService {

    /**
     * 查询作品下全部分镜集及其有序镜头列表
     *
     * @param workId 作品ID
     * @return 按集号升序排列的分镜集列表
     */
    List<StoryboardEpisodeVO> listEpisodes(Long workId);

    /**
     * 精简查询作品下全部分镜集：所有剧集返回镜头数与累计时长统计，仅展开当前活跃单集的镜头明细，
     * 避免首屏加载扫描全季所有分镜集的 {@code takes} 大字段
     *
     * @param workId          作品ID
     * @param activeEpisodeId 期望优先展开镜头明细的分镜集ID（为空或不命中时默认展开首集）
     * @return 按集号升序排列的分镜集列表
     */
    List<StoryboardEpisodeVO> listEpisodesLite(Long workId, Long activeEpisodeId);

    /**
     * 查询单个分镜集及其有序镜头明细（供精简列表切换剧集时按需懒加载）
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     * @return 完整分镜集视图
     */
    StoryboardEpisodeVO getEpisode(Long workId, Long episodeId);

    /**
     * 新建短剧分镜集
     *
     * @param workId 作品ID
     * @param req    创建请求体
     * @return 新建后的分镜集视图
     */
    StoryboardEpisodeVO createEpisode(Long workId, StoryboardEpisodeSaveRequest req);

    /**
     * 局部更新短剧分镜集基本信息
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     * @param req       更新请求体
     * @return 更新后的分镜集视图
     */
    StoryboardEpisodeVO updateEpisode(Long workId, Long episodeId, StoryboardEpisodeUpdateRequest req);

    /**
     * 逻辑删除分镜集，并级联清理其下镜头与单集发行元数据
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     */
    void deleteEpisode(Long workId, Long episodeId);

    /**
     * 整集保存有序镜头列表（覆盖新增、修改、删除、排序与抽卡版本变更）
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     * @param req       镜头列表保存请求体
     * @return 保存后的完整分镜集视图
     */
    StoryboardEpisodeVO saveEpisodeShots(Long workId, Long episodeId, StoryboardShotsSaveRequest req);

    /**
     * 绑定或清除单集整集成片 MP4 地址（支持网页上传或外部剪辑成片直链回写，无需服务端 FFmpeg 转码）
     *
     * @param workId        作品ID
     * @param episodeId     分镜集ID
     * @param finalVideoUrl 整集成片 MP4 直链（为空时清除）
     * @param durationSec   可选整集总时长（秒）
     * @return 更新后的分镜集视图
     */
    default StoryboardEpisodeVO saveFinalVideo(Long workId, Long episodeId, String finalVideoUrl, Integer durationSec) {
        return getEpisode(workId, episodeId);
    }
}
