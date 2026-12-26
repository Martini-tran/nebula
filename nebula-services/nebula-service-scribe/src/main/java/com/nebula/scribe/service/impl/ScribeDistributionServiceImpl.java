package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.EpisodeDistributionSaveRequest;
import com.nebula.scribe.dto.EpisodePlatformReleaseDTO;
import com.nebula.scribe.dto.WorkDistributionConfigSaveRequest;
import com.nebula.scribe.entity.ScribeDistributionConfig;
import com.nebula.scribe.entity.ScribeEpisodeDistribution;
import com.nebula.scribe.entity.ScribeStoryboardEpisode;
import com.nebula.scribe.entity.ScribeWork;
import com.nebula.scribe.enums.EpisodeAccessType;
import com.nebula.scribe.enums.EpisodeStage;
import com.nebula.scribe.enums.PlatformReleaseStatus;
import com.nebula.scribe.enums.PublishPlatform;
import com.nebula.scribe.enums.StoryboardVocab;
import com.nebula.scribe.mapper.ScribeDistributionConfigMapper;
import com.nebula.scribe.mapper.ScribeEpisodeDistributionMapper;
import com.nebula.scribe.mapper.ScribeStoryboardEpisodeMapper;
import com.nebula.scribe.service.ScribeDistributionService;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.util.JsonLists;
import com.nebula.scribe.vo.EpisodeDistributionVO;
import com.nebula.scribe.vo.WorkDistributionConfigVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 剧集生命周期与多平台发行管理服务实现
 * 1. 维护作品级短剧发行配置，缺省提供主流竖屏平台默认配置模板
 * 2. 按 {@code episodeId} 绑定分镜集并持久化单集制片阶段、商业化卡点及多平台发布复盘矩阵
 *
 * @date: 2026-12-26 17:38:00
 * @author xiangqian
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScribeDistributionServiceImpl implements ScribeDistributionService {

    /**
     * 新作品默认启用的主流短剧发行平台
     */
    private static final List<String> DEFAULT_PLATFORMS = List.of(
            PublishPlatform.HONGGUO.getCode(),
            PublishPlatform.DOUYIN.getCode(),
            PublishPlatform.WECHAT_CHANNELS.getCode(),
            PublishPlatform.KUAISHOU.getCode());

    /**
     * 默认免费试看集数
     */
    private static final int DEFAULT_FREE_EPISODE_LIMIT = 10;

    /**
     * 默认计划全剧总集数
     */
    private static final int DEFAULT_PLANNED_TOTAL_EPISODES = 60;

    /**
     * 单集平台发布记录列表反序列化类型引用
     */
    private static final TypeReference<List<EpisodePlatformReleaseDTO>> RELEASE_LIST = new TypeReference<>() {
    };

    /**
     * 作品发行总配置数据访问接口
     */
    private final ScribeDistributionConfigMapper configMapper;

    /**
     * 单集发行记录数据访问接口
     */
    private final ScribeEpisodeDistributionMapper episodeDistMapper;

    /**
     * 分镜集数据访问接口（用于校验单集归属当前作品）
     */
    private final ScribeStoryboardEpisodeMapper episodeMapper;

    /**
     * 作品归属守卫
     */
    private final ScribeWorkGuard workGuard;

    /**
     * 查询作品级短剧发行总配置，未配置时返回默认模板
     *
     * @param workId 作品ID
     * @return 作品级发行总配置视图
     */
    @Override
    public WorkDistributionConfigVO getConfig(Long workId) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        ScribeDistributionConfig cfg = configMapper.selectOne(
                new LambdaQueryWrapper<ScribeDistributionConfig>()
                        .eq(ScribeDistributionConfig::getWorkId, work.getId()));
        if (cfg == null) {
            WorkDistributionConfigVO defaults = new WorkDistributionConfigVO();
            defaults.setWorkId(work.getId());
            defaults.setEnabledPlatforms(DEFAULT_PLATFORMS);
            defaults.setMonetizationModel("freemium_paywall");
            defaults.setFreeEpisodeLimit(DEFAULT_FREE_EPISODE_LIMIT);
            defaults.setDefaultHashtags(List.of());
            defaults.setPlannedTotalEpisodes(DEFAULT_PLANNED_TOTAL_EPISODES);
            return defaults;
        }
        return toConfigVO(cfg);
    }

    /**
     * 保存作品级短剧发行总配置（不存在则创建，存在则更新）
     *
     * @param workId 作品ID
     * @param req    发行总配置请求体
     * @return 保存后的发行总配置视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public WorkDistributionConfigVO saveConfig(Long workId, WorkDistributionConfigSaveRequest req) {
        if (req == null || req.getEnabledPlatforms() == null || !StringUtils.hasText(req.getMonetizationModel())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "发行平台与变现模式不能为空");
        }
        String model = req.getMonetizationModel().trim();
        if (!StoryboardVocab.MONETIZATION_MODELS.contains(model)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "变现模式取值不合法");
        }
        List<String> platforms = validatePlatforms(req.getEnabledPlatforms());
        List<String> hashtags = JsonLists.clean(req.getDefaultHashtags());

        ScribeWork work = workGuard.requireOwnedWork(workId);
        ScribeDistributionConfig existing = configMapper.selectOne(
                new LambdaQueryWrapper<ScribeDistributionConfig>()
                        .eq(ScribeDistributionConfig::getWorkId, work.getId()));

        if (existing == null) {
            ScribeDistributionConfig created = new ScribeDistributionConfig();
            created.setWorkId(work.getId());
            created.setEnabledPlatforms(JsonLists.write(platforms));
            created.setMonetizationModel(model);
            created.setFreeEpisodeLimit(req.getFreeEpisodeLimit());
            created.setFilingNumber(trimToNull(req.getFilingNumber()));
            created.setPromoTagline(trimToNull(req.getPromoTagline()));
            created.setDefaultHashtags(JsonLists.write(hashtags));
            created.setPlannedTotalEpisodes(req.getPlannedTotalEpisodes());
            configMapper.insert(created);
            log.info("作品短剧发行总配置已创建, workId={}, platforms={}, model={}, plannedEpisodes={}",
                    work.getId(), platforms.size(), model, req.getPlannedTotalEpisodes());
            return toConfigVO(created);
        }

        configMapper.update(new ScribeDistributionConfig(), new LambdaUpdateWrapper<ScribeDistributionConfig>()
                .eq(ScribeDistributionConfig::getId, existing.getId())
                .set(ScribeDistributionConfig::getEnabledPlatforms, JsonLists.write(platforms))
                .set(ScribeDistributionConfig::getMonetizationModel, model)
                .set(ScribeDistributionConfig::getFreeEpisodeLimit, req.getFreeEpisodeLimit())
                .set(ScribeDistributionConfig::getFilingNumber, trimToNull(req.getFilingNumber()))
                .set(ScribeDistributionConfig::getPromoTagline, trimToNull(req.getPromoTagline()))
                .set(ScribeDistributionConfig::getDefaultHashtags, JsonLists.write(hashtags))
                .set(ScribeDistributionConfig::getPlannedTotalEpisodes, req.getPlannedTotalEpisodes()));
        log.info("作品短剧发行总配置已更新, workId={}, platforms={}, model={}, plannedEpisodes={}",
                work.getId(), platforms.size(), model, req.getPlannedTotalEpisodes());
        ScribeDistributionConfig refreshed = configMapper.selectById(existing.getId());
        return toConfigVO(refreshed != null ? refreshed : existing);
    }

    /**
     * 查询作品下全部单集的制片与多平台发行记录
     *
     * @param workId 作品ID
     * @return 单集发行元数据列表
     */
    @Override
    public List<EpisodeDistributionVO> listEpisodeDistributions(Long workId) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        List<ScribeEpisodeDistribution> list = episodeDistMapper.selectList(
                new LambdaQueryWrapper<ScribeEpisodeDistribution>()
                        .eq(ScribeEpisodeDistribution::getWorkId, work.getId())
                        .orderByAsc(ScribeEpisodeDistribution::getEpisodeId));
        return list.stream().map(this::toEpisodeDistVO).toList();
    }

    /**
     * 保存单集的制片阶段、商业化卡点、封面文案及各平台发布记录
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     * @param req       单集发行保存请求体
     * @return 保存后的单集发行元数据视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public EpisodeDistributionVO saveEpisodeDistribution(Long workId,
                                                         Long episodeId,
                                                         EpisodeDistributionSaveRequest req) {
        if (req == null || !StringUtils.hasText(req.getStage()) || !StringUtils.hasText(req.getAccessType())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "制片阶段与商业化解锁策略不能为空");
        }
        String stage = req.getStage().trim();
        if (!EpisodeStage.isValid(stage)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "剧集制片阶段取值不合法");
        }
        String accessType = req.getAccessType().trim();
        if (!EpisodeAccessType.isValid(accessType)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "商业化解锁策略取值不合法");
        }

        ScribeWork work = workGuard.requireOwnedWork(workId);
        ensureEpisodeOwned(work.getId(), episodeId);

        List<EpisodePlatformReleaseDTO> releases = normalizeReleases(req.getReleases());
        ScribeEpisodeDistribution existing = episodeDistMapper.selectOne(
                new LambdaQueryWrapper<ScribeEpisodeDistribution>()
                        .eq(ScribeEpisodeDistribution::getWorkId, work.getId())
                        .eq(ScribeEpisodeDistribution::getEpisodeId, episodeId));

        if (existing == null) {
            ScribeEpisodeDistribution created = new ScribeEpisodeDistribution();
            created.setWorkId(work.getId());
            created.setEpisodeId(episodeId);
            created.setStage(stage);
            created.setAccessType(accessType);
            created.setPlannedReleaseDate(trimToNull(req.getPlannedReleaseDate()));
            created.setCoverUrl(trimToNull(req.getCoverUrl()));
            created.setCoverTitle(trimToNull(req.getCoverTitle()));
            created.setProducerNote(trimToNull(req.getProducerNote()));
            created.setReleases(JsonLists.writeObjects(releases));
            episodeDistMapper.insert(created);
            log.info("单集发行元数据已创建, episodeId={}, workId={}, stage={}, accessType={}, platforms={}",
                    episodeId, work.getId(), stage, accessType, releases.size());
            return toEpisodeDistVO(created);
        }

        episodeDistMapper.update(new ScribeEpisodeDistribution(),
                new LambdaUpdateWrapper<ScribeEpisodeDistribution>()
                        .eq(ScribeEpisodeDistribution::getId, existing.getId())
                        .set(ScribeEpisodeDistribution::getStage, stage)
                        .set(ScribeEpisodeDistribution::getAccessType, accessType)
                        .set(ScribeEpisodeDistribution::getPlannedReleaseDate, trimToNull(req.getPlannedReleaseDate()))
                        .set(ScribeEpisodeDistribution::getCoverUrl, trimToNull(req.getCoverUrl()))
                        .set(ScribeEpisodeDistribution::getCoverTitle, trimToNull(req.getCoverTitle()))
                        .set(ScribeEpisodeDistribution::getProducerNote, trimToNull(req.getProducerNote()))
                        .set(ScribeEpisodeDistribution::getReleases, JsonLists.writeObjects(releases)));
        log.info("单集发行元数据已更新, episodeId={}, workId={}, stage={}, accessType={}, platforms={}",
                episodeId, work.getId(), stage, accessType, releases.size());
        ScribeEpisodeDistribution refreshed = episodeDistMapper.selectById(existing.getId());
        return toEpisodeDistVO(refreshed != null ? refreshed : existing);
    }

    /**
     * 校验发行平台列表合法性并去重保序
     *
     * @param raw 原始平台编码列表
     * @return 校验清洗后的平台编码列表
     */
    private List<String> validatePlatforms(List<String> raw) {
        List<String> cleaned = JsonLists.clean(raw);
        for (String code : cleaned) {
            if (!PublishPlatform.isValid(code)) {
                throw new BizException(HttpStatus.BAD_REQUEST, "存在不支持的发行平台编码");
            }
        }
        return cleaned;
    }

    /**
     * 校验并规范化单集在各平台的发布记录列表，按平台编码去重
     *
     * @param raw 原始平台发布记录
     * @return 规范化后的列表
     */
    private List<EpisodePlatformReleaseDTO> normalizeReleases(List<EpisodePlatformReleaseDTO> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        Map<String, EpisodePlatformReleaseDTO> byPlatform = new LinkedHashMap<>();
        for (EpisodePlatformReleaseDTO item : raw) {
            if (item == null || !StringUtils.hasText(item.getPlatform())) {
                throw new BizException(HttpStatus.BAD_REQUEST, "平台发布记录缺少平台编码");
            }
            String platform = item.getPlatform().trim();
            if (!PublishPlatform.isValid(platform)) {
                throw new BizException(HttpStatus.BAD_REQUEST, "平台发布记录包含不支持的平台编码");
            }
            String status = StringUtils.hasText(item.getStatus())
                    ? item.getStatus().trim()
                    : PlatformReleaseStatus.UNSCHEDULED.getCode();
            if (!PlatformReleaseStatus.isValid(status)) {
                throw new BizException(HttpStatus.BAD_REQUEST, "平台发布状态取值不合法");
            }

            EpisodePlatformReleaseDTO clean = new EpisodePlatformReleaseDTO();
            clean.setPlatform(platform);
            clean.setStatus(status);
            clean.setCustomTitle(trimToNull(item.getCustomTitle()));
            clean.setHashtags(JsonLists.clean(item.getHashtags()));
            clean.setPublishAt(trimToNull(item.getPublishAt()));
            clean.setPublishUrl(trimToNull(item.getPublishUrl()));
            clean.setReviewNote(trimToNull(item.getReviewNote()));
            clean.setViews(item.getViews());
            clean.setCompletionRate(item.getCompletionRate());
            clean.setUpdateTime(StringUtils.hasText(item.getUpdateTime())
                    ? item.getUpdateTime().trim()
                    : LocalDateTime.now().toString());
            byPlatform.put(platform, clean);
        }
        return new ArrayList<>(byPlatform.values());
    }

    /**
     * 校验分镜集存在且属于当前作品
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     */
    private void ensureEpisodeOwned(Long workId, Long episodeId) {
        Long count = episodeId == null ? 0L : episodeMapper.selectCount(
                new LambdaQueryWrapper<ScribeStoryboardEpisode>()
                        .eq(ScribeStoryboardEpisode::getId, episodeId)
                        .eq(ScribeStoryboardEpisode::getWorkId, workId));
        if (count == null || count <= 0L) {
            log.warn("单集发行关联分镜集不存在或跨作品, workId={}, episodeId={}", workId, episodeId);
            throw new BizException(HttpStatus.NOT_FOUND, "分镜集不存在");
        }
    }

    /**
     * 将作品发行配置实体转换为响应视图
     *
     * @param cfg 发行配置实体
     * @return 发行配置视图
     */
    private WorkDistributionConfigVO toConfigVO(ScribeDistributionConfig cfg) {
        WorkDistributionConfigVO vo = new WorkDistributionConfigVO();
        vo.setWorkId(cfg.getWorkId());
        vo.setEnabledPlatforms(JsonLists.read(cfg.getEnabledPlatforms()));
        vo.setMonetizationModel(cfg.getMonetizationModel());
        vo.setFreeEpisodeLimit(cfg.getFreeEpisodeLimit());
        vo.setFilingNumber(cfg.getFilingNumber());
        vo.setPromoTagline(cfg.getPromoTagline());
        vo.setDefaultHashtags(JsonLists.read(cfg.getDefaultHashtags()));
        vo.setPlannedTotalEpisodes(cfg.getPlannedTotalEpisodes());
        vo.setUpdateTime(cfg.getUpdateTime());
        return vo;
    }

    /**
     * 将单集发行实体转换为响应视图
     *
     * @param entity 单集发行实体
     * @return 单集发行视图
     */
    private EpisodeDistributionVO toEpisodeDistVO(ScribeEpisodeDistribution entity) {
        EpisodeDistributionVO vo = new EpisodeDistributionVO();
        vo.setEpisodeId(entity.getEpisodeId() != null ? String.valueOf(entity.getEpisodeId()) : null);
        vo.setWorkId(entity.getWorkId());
        vo.setStage(entity.getStage());
        vo.setAccessType(entity.getAccessType());
        vo.setPlannedReleaseDate(entity.getPlannedReleaseDate());
        vo.setCoverUrl(entity.getCoverUrl());
        vo.setCoverTitle(entity.getCoverTitle());
        vo.setProducerNote(entity.getProducerNote());
        vo.setReleases(JsonLists.readObjects(entity.getReleases(), RELEASE_LIST));
        vo.setUpdateTime(entity.getUpdateTime());
        return vo;
    }

    /**
     * 去除首尾空白并将空串规范为 null
     *
     * @param value 原始字符串
     * @return 规范化后的字符串或 null
     */
    private static String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
