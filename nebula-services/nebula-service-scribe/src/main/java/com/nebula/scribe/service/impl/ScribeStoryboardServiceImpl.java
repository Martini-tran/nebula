package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.EpisodeShotStatsDTO;
import com.nebula.scribe.dto.ShotCharacterBindingDTO;
import com.nebula.scribe.dto.ShotTakeDTO;
import com.nebula.scribe.dto.ShotVideoConfigDTO;
import com.nebula.scribe.dto.StoryboardEpisodeSaveRequest;
import com.nebula.scribe.dto.StoryboardEpisodeUpdateRequest;
import com.nebula.scribe.dto.StoryboardShotsSaveRequest;
import com.nebula.scribe.entity.ScribeChapter;
import com.nebula.scribe.entity.ScribeEpisodeDistribution;
import com.nebula.scribe.entity.ScribeStoryboardEpisode;
import com.nebula.scribe.entity.ScribeStoryboardShot;
import com.nebula.scribe.entity.ScribeTimelineEvent;
import com.nebula.scribe.entity.ScribeWork;
import com.nebula.scribe.enums.ShotStatus;
import com.nebula.scribe.enums.StoryboardVocab;
import com.nebula.scribe.mapper.ScribeChapterMapper;
import com.nebula.scribe.mapper.ScribeEpisodeDistributionMapper;
import com.nebula.scribe.mapper.ScribeStoryboardEpisodeMapper;
import com.nebula.scribe.mapper.ScribeStoryboardShotMapper;
import com.nebula.scribe.mapper.ScribeTimelineEventMapper;
import com.nebula.scribe.media.ScribeMediaSigner;
import com.nebula.scribe.service.ScribeStoryboardService;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.util.JsonLists;
import com.nebula.scribe.vo.StoryboardEpisodeVO;
import com.nebula.scribe.vo.StoryboardShotVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 短剧分镜台服务实现
 * 1. 维护作品下分镜集及其有序镜头，批量查询规避 N+1，并对关联章节与时间线事件做同作品校验
 * 2. 将抽卡版本池内的内联 DataURI 首帧自动转为可缓存签名直链，并在保存回写时无感还原原始数据
 * 3. 在单事务内以增量差异方式同步整集镜头（跳过未变更行、更新变更行、插入新增、软删移除），保障排序与抽卡版本池一致性
 *
 * @date: 2026-12-26 17:38:00
 * @author xiangqian
 */
@Slf4j
@Service
public class ScribeStoryboardServiceImpl implements ScribeStoryboardService {

    /**
     * 镜头稀疏排序步长
     */
    private static final int SORT_STEP = 1000;

    /**
     * 默认单镜时长（单位：秒）
     */
    private static final int DEFAULT_SHOT_DURATION_SEC = 4;

    /**
     * 默认镜头张力值（1~5）
     */
    private static final int DEFAULT_TENSION = 3;

    /**
     * 角色造型绑定数组反序列化类型引用
     */
    private static final TypeReference<List<ShotCharacterBindingDTO>> BINDING_LIST = new TypeReference<>() {
    };

    /**
     * 抽卡版本池数组反序列化类型引用
     */
    private static final TypeReference<List<ShotTakeDTO>> TAKE_LIST = new TypeReference<>() {
    };

    /**
     * 分镜集数据访问接口
     */
    private final ScribeStoryboardEpisodeMapper episodeMapper;

    /**
     * 分镜镜头数据访问接口
     */
    private final ScribeStoryboardShotMapper shotMapper;

    /**
     * 单集发行元数据数据访问接口（删集时级联软删）
     */
    private final ScribeEpisodeDistributionMapper distributionMapper;

    /**
     * 章节数据访问接口（校验改编章节归属）
     */
    private final ScribeChapterMapper chapterMapper;

    /**
     * 时间线事件数据访问接口（校验关联时间线事件归属）
     */
    private final ScribeTimelineEventMapper timelineMapper;

    /**
     * 作品归属守卫
     */
    private final ScribeWorkGuard workGuard;

    /**
     * 分镜抽卡首帧二进制直链签名器
     */
    private final ScribeMediaSigner mediaSigner;

    /**
     * 构造短剧分镜台服务（Spring 自动装配入口）
     *
     * @param episodeMapper      分镜集 Mapper
     * @param shotMapper         分镜镜头 Mapper
     * @param distributionMapper 单集发行记录 Mapper
     * @param chapterMapper      章节 Mapper
     * @param timelineMapper     时间线事件 Mapper
     * @param workGuard          作品归属守卫
     * @param mediaSigner        分镜媒体签名器
     */
    @Autowired
    public ScribeStoryboardServiceImpl(ScribeStoryboardEpisodeMapper episodeMapper,
                                       ScribeStoryboardShotMapper shotMapper,
                                       ScribeEpisodeDistributionMapper distributionMapper,
                                       ScribeChapterMapper chapterMapper,
                                       ScribeTimelineEventMapper timelineMapper,
                                       ScribeWorkGuard workGuard,
                                       ScribeMediaSigner mediaSigner) {
        this.episodeMapper = episodeMapper;
        this.shotMapper = shotMapper;
        this.distributionMapper = distributionMapper;
        this.chapterMapper = chapterMapper;
        this.timelineMapper = timelineMapper;
        this.workGuard = workGuard;
        this.mediaSigner = mediaSigner;
    }

    /**
     * 构造短剧分镜台服务（兼容单测的默认签名器重载）
     *
     * @param episodeMapper      分镜集 Mapper
     * @param shotMapper         分镜镜头 Mapper
     * @param distributionMapper 单集发行记录 Mapper
     * @param chapterMapper      章节 Mapper
     * @param timelineMapper     时间线事件 Mapper
     * @param workGuard          作品归属守卫
     */
    public ScribeStoryboardServiceImpl(ScribeStoryboardEpisodeMapper episodeMapper,
                                       ScribeStoryboardShotMapper shotMapper,
                                       ScribeEpisodeDistributionMapper distributionMapper,
                                       ScribeChapterMapper chapterMapper,
                                       ScribeTimelineEventMapper timelineMapper,
                                       ScribeWorkGuard workGuard) {
        this(episodeMapper, shotMapper, distributionMapper, chapterMapper, timelineMapper,
                workGuard, new ScribeMediaSigner());
    }

    /**
     * 查询作品下全部分镜集及其有序镜头列表
     *
     * @param workId 作品ID
     * @return 按集号升序排列的分镜集列表
     */
    @Override
    public List<StoryboardEpisodeVO> listEpisodes(Long workId) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        List<ScribeStoryboardEpisode> episodes = episodeMapper.selectList(
                new LambdaQueryWrapper<ScribeStoryboardEpisode>()
                        .eq(ScribeStoryboardEpisode::getWorkId, work.getId())
                        .orderByAsc(ScribeStoryboardEpisode::getEpisodeNo)
                        .orderByAsc(ScribeStoryboardEpisode::getId));
        if (episodes.isEmpty()) {
            return List.of();
        }

        List<Long> episodeIds = episodes.stream().map(ScribeStoryboardEpisode::getId).toList();
        List<ScribeStoryboardShot> allShots = shotMapper.selectList(
                new LambdaQueryWrapper<ScribeStoryboardShot>()
                        .eq(ScribeStoryboardShot::getWorkId, work.getId())
                        .in(ScribeStoryboardShot::getEpisodeId, episodeIds)
                        .orderByAsc(ScribeStoryboardShot::getSortOrder)
                        .orderByAsc(ScribeStoryboardShot::getId));
        Map<Long, List<ScribeStoryboardShot>> shotsByEpisode = allShots.stream()
                .collect(Collectors.groupingBy(ScribeStoryboardShot::getEpisodeId));

        return episodes.stream()
                .map(ep -> toEpisodeVO(ep, shotsByEpisode.getOrDefault(ep.getId(), Collections.emptyList())))
                .toList();
    }

    /**
     * 精简查询作品下全部分镜集：非活跃集仅查聚合统计不读大字段，活跃集返回完整镜头明细
     *
     * @param workId          作品ID
     * @param activeEpisodeId 期望展开的分镜集ID（为空或不命中时默认首集）
     * @return 按集号升序排列的分镜集列表
     */
    @Override
    public List<StoryboardEpisodeVO> listEpisodesLite(Long workId, Long activeEpisodeId) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        List<ScribeStoryboardEpisode> episodes = episodeMapper.selectList(
                new LambdaQueryWrapper<ScribeStoryboardEpisode>()
                        .eq(ScribeStoryboardEpisode::getWorkId, work.getId())
                        .orderByAsc(ScribeStoryboardEpisode::getEpisodeNo)
                        .orderByAsc(ScribeStoryboardEpisode::getId));
        if (episodes.isEmpty()) {
            return List.of();
        }

        List<Long> episodeIds = episodes.stream().map(ScribeStoryboardEpisode::getId).toList();
        List<EpisodeShotStatsDTO> statsList = shotMapper.selectEpisodeStats(work.getId(), episodeIds);
        Map<Long, EpisodeShotStatsDTO> statsByEpisode = statsList == null
                ? Collections.emptyMap()
                : statsList.stream().collect(Collectors.toMap(
                        EpisodeShotStatsDTO::getEpisodeId, s -> s, (a, b) -> a));

        Long targetEpisodeId = episodes.stream()
                .map(ScribeStoryboardEpisode::getId)
                .filter(id -> activeEpisodeId != null && activeEpisodeId.equals(id))
                .findFirst()
                .orElse(episodes.getFirst().getId());

        List<ScribeStoryboardShot> activeShots = queryEpisodeShots(work.getId(), targetEpisodeId);
        log.debug("精简加载分镜集列表完成, workId={}, totalEpisodes={}, activeEpisodeId={}, activeShots={}",
                work.getId(), episodes.size(), targetEpisodeId, activeShots.size());

        return episodes.stream()
                .map(ep -> targetEpisodeId.equals(ep.getId())
                        ? toEpisodeVO(ep, activeShots)
                        : toEpisodeSummaryVO(ep, statsByEpisode.get(ep.getId())))
                .toList();
    }

    /**
     * 查询单个分镜集及其有序镜头明细
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     * @return 完整分镜集视图
     */
    @Override
    public StoryboardEpisodeVO getEpisode(Long workId, Long episodeId) {
        ScribeStoryboardEpisode episode = requireOwnedEpisode(workId, episodeId);
        return toEpisodeVO(episode, queryEpisodeShots(episode.getWorkId(), episode.getId()));
    }

    /**
     * 新建短剧分镜集并校验改编来源章节与时间线事件归属
     *
     * @param workId 作品ID
     * @param req    创建请求体
     * @return 新建后的分镜集视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public StoryboardEpisodeVO createEpisode(Long workId, StoryboardEpisodeSaveRequest req) {
        if (req == null || req.getEpisodeNo() == null || !StringUtils.hasText(req.getTitle())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "剧集编号与标题不能为空");
        }
        ScribeWork work = workGuard.requireOwnedWork(workId);
        List<Long> chapterIds = JsonLists.cleanLongs(req.getChapterIds());
        List<Long> timelineIds = JsonLists.cleanLongs(req.getTimelineEventIds());
        ensureChaptersOwned(work.getId(), chapterIds);
        ensureTimelineEventsOwned(work.getId(), timelineIds);

        ScribeStoryboardEpisode entity = new ScribeStoryboardEpisode();
        entity.setWorkId(work.getId());
        entity.setEpisodeNo(req.getEpisodeNo());
        entity.setTitle(req.getTitle().trim());
        entity.setChapterIds(JsonLists.writeLongs(chapterIds));
        entity.setTimelineEventIds(JsonLists.writeLongs(timelineIds));
        entity.setAspectRatio(StringUtils.hasText(req.getAspectRatio()) ? req.getAspectRatio().trim() : "9:16");
        entity.setTargetDurationSec(req.getTargetDurationSec() != null ? req.getTargetDurationSec() : 75);
        entity.setHook(trimToNull(req.getHook()));
        entity.setClimax(trimToNull(req.getClimax()));
        entity.setCliffhanger(trimToNull(req.getCliffhanger()));
        episodeMapper.insert(entity);

        log.info("短剧分镜集已创建, episodeId={}, workId={}, episodeNo={}",
                entity.getId(), work.getId(), entity.getEpisodeNo());
        return toEpisodeVO(entity, List.of());
    }

    /**
     * 局部更新短剧分镜集基本信息
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     * @param req       更新请求体
     * @return 更新后的分镜集视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public StoryboardEpisodeVO updateEpisode(Long workId, Long episodeId, StoryboardEpisodeUpdateRequest req) {
        if (req == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请求参数不能为空");
        }
        ScribeStoryboardEpisode current = requireOwnedEpisode(workId, episodeId);

        LambdaUpdateWrapper<ScribeStoryboardEpisode> wrapper = new LambdaUpdateWrapper<ScribeStoryboardEpisode>()
                .eq(ScribeStoryboardEpisode::getId, current.getId())
                .eq(ScribeStoryboardEpisode::getWorkId, current.getWorkId());

        if (req.getEpisodeNo() != null) {
            wrapper.set(ScribeStoryboardEpisode::getEpisodeNo, req.getEpisodeNo());
        }
        if (req.getTitle() != null) {
            if (!StringUtils.hasText(req.getTitle())) {
                throw new BizException(HttpStatus.BAD_REQUEST, "单集标题不能为空");
            }
            wrapper.set(ScribeStoryboardEpisode::getTitle, req.getTitle().trim());
        }
        if (req.getChapterIds() != null) {
            List<Long> chapterIds = JsonLists.cleanLongs(req.getChapterIds());
            ensureChaptersOwned(current.getWorkId(), chapterIds);
            wrapper.set(ScribeStoryboardEpisode::getChapterIds, JsonLists.writeLongs(chapterIds));
        }
        if (req.getTimelineEventIds() != null) {
            List<Long> timelineIds = JsonLists.cleanLongs(req.getTimelineEventIds());
            ensureTimelineEventsOwned(current.getWorkId(), timelineIds);
            wrapper.set(ScribeStoryboardEpisode::getTimelineEventIds, JsonLists.writeLongs(timelineIds));
        }
        if (req.getAspectRatio() != null && StringUtils.hasText(req.getAspectRatio())) {
            wrapper.set(ScribeStoryboardEpisode::getAspectRatio, req.getAspectRatio().trim());
        }
        if (req.getTargetDurationSec() != null) {
            wrapper.set(ScribeStoryboardEpisode::getTargetDurationSec, req.getTargetDurationSec());
        }
        if (req.getHook() != null) {
            wrapper.set(ScribeStoryboardEpisode::getHook, trimToNull(req.getHook()));
        }
        if (req.getClimax() != null) {
            wrapper.set(ScribeStoryboardEpisode::getClimax, trimToNull(req.getClimax()));
        }
        if (req.getCliffhanger() != null) {
            wrapper.set(ScribeStoryboardEpisode::getCliffhanger, trimToNull(req.getCliffhanger()));
        }

        episodeMapper.update(new ScribeStoryboardEpisode(), wrapper);
        log.info("短剧分镜集已更新, episodeId={}, workId={}", current.getId(), current.getWorkId());
        return loadEpisodeVO(current.getWorkId(), current.getId());
    }

    /**
     * 逻辑删除分镜集并级联清理下属镜头与发行元数据
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteEpisode(Long workId, Long episodeId) {
        ScribeStoryboardEpisode current = requireOwnedEpisode(workId, episodeId);
        LocalDateTime now = LocalDateTime.now();

        shotMapper.update(new ScribeStoryboardShot(), new LambdaUpdateWrapper<ScribeStoryboardShot>()
                .eq(ScribeStoryboardShot::getWorkId, current.getWorkId())
                .eq(ScribeStoryboardShot::getEpisodeId, current.getId())
                .set(ScribeStoryboardShot::getDeleteTime, now));
        shotMapper.delete(new LambdaQueryWrapper<ScribeStoryboardShot>()
                .eq(ScribeStoryboardShot::getWorkId, current.getWorkId())
                .eq(ScribeStoryboardShot::getEpisodeId, current.getId()));

        distributionMapper.update(new ScribeEpisodeDistribution(), new LambdaUpdateWrapper<ScribeEpisodeDistribution>()
                .eq(ScribeEpisodeDistribution::getWorkId, current.getWorkId())
                .eq(ScribeEpisodeDistribution::getEpisodeId, current.getId())
                .set(ScribeEpisodeDistribution::getDeleteTime, now));
        distributionMapper.delete(new LambdaQueryWrapper<ScribeEpisodeDistribution>()
                .eq(ScribeEpisodeDistribution::getWorkId, current.getWorkId())
                .eq(ScribeEpisodeDistribution::getEpisodeId, current.getId()));

        ScribeStoryboardEpisode patch = new ScribeStoryboardEpisode();
        patch.setId(current.getId());
        patch.setDeleteTime(now);
        episodeMapper.updateById(patch);
        episodeMapper.deleteById(current.getId());

        log.info("短剧分镜集已删除, episodeId={}, workId={}, episodeNo={}",
                current.getId(), current.getWorkId(), current.getEpisodeNo());
    }

    /**
     * 整集保存有序镜头列表：匹配已有ID则就地更新，未匹配则新增，缺失则逻辑删除
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     * @param req       镜头列表保存请求体
     * @return 保存后的完整分镜集视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public StoryboardEpisodeVO saveEpisodeShots(Long workId, Long episodeId, StoryboardShotsSaveRequest req) {
        if (req == null || req.getShots() == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "镜头列表不能为空");
        }
        ScribeStoryboardEpisode episode = requireOwnedEpisode(workId, episodeId);
        List<StoryboardShotsSaveRequest.StoryboardShotItem> items = req.getShots();

        List<ScribeStoryboardShot> existingList = queryEpisodeShots(episode.getWorkId(), episode.getId());
        Map<Long, ScribeStoryboardShot> existingById = new LinkedHashMap<>();
        Map<String, String> existingTakeUrls = new HashMap<>();
        for (ScribeStoryboardShot shot : existingList) {
            existingById.put(shot.getId(), shot);
            indexShotTakeUrls(shot, existingTakeUrls);
        }
        Map<Long, Map<String, String>> crossShotTakeCache = new HashMap<>();

        int inserted = 0;
        int updated = 0;
        int skipped = 0;
        for (int i = 0; i < items.size(); i++) {
            StoryboardShotsSaveRequest.StoryboardShotItem item = items.get(i);
            int sortOrder = (i + 1) * SORT_STEP;
            Long parsedId = parsePositiveLong(item.getId());
            ScribeStoryboardShot matched = parsedId != null ? existingById.remove(parsedId) : null;

            ScribeStoryboardShot entity = buildShotEntity(
                    episode.getWorkId(), episode.getId(), sortOrder, item, existingTakeUrls, crossShotTakeCache);
            if (matched != null) {
                entity.setId(matched.getId());
                if (isShotUnchanged(matched, entity)) {
                    skipped++;
                } else {
                    shotMapper.update(new ScribeStoryboardShot(), buildShotUpdateWrapper(entity));
                    updated++;
                }
            } else {
                shotMapper.insert(entity);
                inserted++;
            }
        }

        int deleted = 0;
        if (!existingById.isEmpty()) {
            LocalDateTime now = LocalDateTime.now();
            List<Long> removedIds = new ArrayList<>(existingById.keySet());
            shotMapper.update(new ScribeStoryboardShot(), new LambdaUpdateWrapper<ScribeStoryboardShot>()
                    .eq(ScribeStoryboardShot::getWorkId, episode.getWorkId())
                    .eq(ScribeStoryboardShot::getEpisodeId, episode.getId())
                    .in(ScribeStoryboardShot::getId, removedIds)
                    .set(ScribeStoryboardShot::getDeleteTime, now));
            shotMapper.delete(new LambdaQueryWrapper<ScribeStoryboardShot>()
                    .eq(ScribeStoryboardShot::getWorkId, episode.getWorkId())
                    .eq(ScribeStoryboardShot::getEpisodeId, episode.getId())
                    .in(ScribeStoryboardShot::getId, removedIds));
            deleted = removedIds.size();
        }

        episodeMapper.update(new ScribeStoryboardEpisode(), new LambdaUpdateWrapper<ScribeStoryboardEpisode>()
                .eq(ScribeStoryboardEpisode::getId, episode.getId())
                .set(ScribeStoryboardEpisode::getUpdateTime, LocalDateTime.now()));

        log.info("分镜镜头整集保存完成, episodeId={}, workId={}, total={}, inserted={}, updated={}, skipped={}, deleted={}",
                episode.getId(), episode.getWorkId(), items.size(), inserted, updated, skipped, deleted);
        return loadEpisodeVO(episode.getWorkId(), episode.getId());
    }

    /**
     * 绑定或清除单集整集成片 MP4 直链
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public StoryboardEpisodeVO saveFinalVideo(Long workId, Long episodeId, String finalVideoUrl, Integer durationSec) {
        ScribeStoryboardEpisode episode = requireOwnedEpisode(workId, episodeId);
        String cleanUrl = StringUtils.hasText(finalVideoUrl) ? finalVideoUrl.trim() : null;
        Integer safeDuration = (durationSec != null && durationSec > 0) ? durationSec : null;
        LocalDateTime now = LocalDateTime.now();

        episodeMapper.update(new ScribeStoryboardEpisode(), new LambdaUpdateWrapper<ScribeStoryboardEpisode>()
                .eq(ScribeStoryboardEpisode::getId, episode.getId())
                .eq(ScribeStoryboardEpisode::getWorkId, episode.getWorkId())
                .set(ScribeStoryboardEpisode::getFinalVideoUrl, cleanUrl)
                .set(ScribeStoryboardEpisode::getFinalVideoDurationSec, cleanUrl != null ? safeDuration : null)
                .set(ScribeStoryboardEpisode::getFinalVideoUpdatedAt, cleanUrl != null ? now : null)
                .set(ScribeStoryboardEpisode::getUpdateTime, now));

        log.info("单集整集成片地址已更新, episodeId={}, workId={}, hasFinalVideo={}",
                episode.getId(), episode.getWorkId(), cleanUrl != null);
        return loadEpisodeVO(episode.getWorkId(), episode.getId());
    }

    /**
     * 将单镜请求项校验并规范化为持久化实体，同时把站内签名直链还原为原存库地址
     *
     * @param workId             作品ID
     * @param episodeId          分镜集ID
     * @param sortOrder          集内稀疏排序值
     * @param item               单镜请求项
     * @param existingTakeUrls   本集既有抽卡原地址索引（key 为 shotId:takeId）
     * @param crossShotTakeCache 跨集同作品镜头抽卡原地址按需缓存
     * @return 规范化后的镜头实体
     */
    private ScribeStoryboardShot buildShotEntity(Long workId,
                                                 Long episodeId,
                                                 int sortOrder,
                                                 StoryboardShotsSaveRequest.StoryboardShotItem item,
                                                 Map<String, String> existingTakeUrls,
                                                 Map<Long, Map<String, String>> crossShotTakeCache) {
        String shotSize = requireVocab(item.getShotSize(), StoryboardVocab.SHOT_SIZES, "medium", "景别");
        String cameraMove = requireVocab(item.getCameraMove(), StoryboardVocab.CAMERA_MOVES, "static", "运镜方式");
        String cameraAngle = requireVocab(item.getCameraAngle(), StoryboardVocab.CAMERA_ANGLES, "eye", "机位角度");
        String continuity = requireVocab(item.getContinuity(), StoryboardVocab.CONTINUITIES, "cut", "剪辑续接方式");
        String beatType = requireVocab(item.getBeatType(), StoryboardVocab.BEAT_TYPES, "setup", "剧情节拍");
        String voiceMode = requireVocab(item.getVoiceMode(), StoryboardVocab.VOICE_MODES, "lipsync", "口型驱动模式");
        String status = StringUtils.hasText(item.getStatus()) ? item.getStatus().trim() : ShotStatus.DRAFT.getCode();
        if (!ShotStatus.isValid(status)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "镜头出片状态取值不合法");
        }

        int durationSec = item.getDurationSec() != null ? item.getDurationSec() : DEFAULT_SHOT_DURATION_SEC;
        if (durationSec < 1 || durationSec > 120) {
            throw new BizException(HttpStatus.BAD_REQUEST, "单镜时长必须在 1~120 秒之间");
        }
        int tension = item.getTension() != null ? item.getTension() : DEFAULT_TENSION;
        if (tension < 1 || tension > 5) {
            throw new BizException(HttpStatus.BAD_REQUEST, "镜头情绪张力值必须在 1~5 之间");
        }

        List<ShotCharacterBindingDTO> bindings = normalizeBindings(item.getCharacterBindings());
        List<ShotTakeDTO> takes = normalizeTakes(workId, item.getTakes(), existingTakeUrls, crossShotTakeCache);

        ScribeStoryboardShot entity = new ScribeStoryboardShot();
        entity.setWorkId(workId);
        entity.setEpisodeId(episodeId);
        entity.setSortOrder(sortOrder);
        entity.setDurationSec(durationSec);
        entity.setShotSize(shotSize);
        entity.setCameraMove(cameraMove);
        entity.setCameraAngle(cameraAngle);
        entity.setContinuity(continuity);
        entity.setTransitionNote(trimToNull(item.getTransitionNote()));
        entity.setSourceChapterId(item.getSourceChapterId());
        entity.setSourceParagraphs(JsonLists.writeInts(item.getSourceParagraphs()));
        entity.setSourceQuote(trimToNull(item.getSourceQuote()));
        entity.setTimelineEventId(item.getTimelineEventId());
        entity.setBeatType(beatType);
        entity.setTension(tension);
        entity.setCharacterBindings(JsonLists.writeObjects(bindings));
        entity.setLocationId(item.getLocationId());
        entity.setLocationGroupId(trimToNull(item.getLocationGroupId()));
        entity.setItemIds(JsonLists.writeLongs(item.getItemIds()));
        entity.setVisualAction(item.getVisualAction() != null ? item.getVisualAction().trim() : "");
        entity.setDialogue(trimToNull(item.getDialogue()));
        entity.setSpeakerId(item.getSpeakerId());
        entity.setVoiceMode(voiceMode);
        entity.setSfx(trimToNull(item.getSfx()));
        entity.setImagePrompt(trimToNull(item.getImagePrompt()));
        entity.setVideoPrompt(trimToNull(item.getVideoPrompt()));
        entity.setVideoConfig(JsonLists.writeObject(normalizeVideoConfig(item.getVideoConfig())));
        entity.setStatus(status);
        entity.setTakes(JsonLists.writeObjects(takes));
        return entity;
    }

    /**
     * 构造支持显式置空字段的镜头更新条件
     *
     * @param entity 规范化后的镜头实体（须携带主键、workId 与 episodeId）
     * @return 更新包装器
     */
    private LambdaUpdateWrapper<ScribeStoryboardShot> buildShotUpdateWrapper(ScribeStoryboardShot entity) {
        return new LambdaUpdateWrapper<ScribeStoryboardShot>()
                .eq(ScribeStoryboardShot::getId, entity.getId())
                .eq(ScribeStoryboardShot::getWorkId, entity.getWorkId())
                .eq(ScribeStoryboardShot::getEpisodeId, entity.getEpisodeId())
                .set(ScribeStoryboardShot::getSortOrder, entity.getSortOrder())
                .set(ScribeStoryboardShot::getDurationSec, entity.getDurationSec())
                .set(ScribeStoryboardShot::getShotSize, entity.getShotSize())
                .set(ScribeStoryboardShot::getCameraMove, entity.getCameraMove())
                .set(ScribeStoryboardShot::getCameraAngle, entity.getCameraAngle())
                .set(ScribeStoryboardShot::getContinuity, entity.getContinuity())
                .set(ScribeStoryboardShot::getTransitionNote, entity.getTransitionNote())
                .set(ScribeStoryboardShot::getSourceChapterId, entity.getSourceChapterId())
                .set(ScribeStoryboardShot::getSourceParagraphs, entity.getSourceParagraphs())
                .set(ScribeStoryboardShot::getSourceQuote, entity.getSourceQuote())
                .set(ScribeStoryboardShot::getTimelineEventId, entity.getTimelineEventId())
                .set(ScribeStoryboardShot::getBeatType, entity.getBeatType())
                .set(ScribeStoryboardShot::getTension, entity.getTension())
                .set(ScribeStoryboardShot::getCharacterBindings, entity.getCharacterBindings())
                .set(ScribeStoryboardShot::getLocationId, entity.getLocationId())
                .set(ScribeStoryboardShot::getLocationGroupId, entity.getLocationGroupId())
                .set(ScribeStoryboardShot::getItemIds, entity.getItemIds())
                .set(ScribeStoryboardShot::getVisualAction, entity.getVisualAction())
                .set(ScribeStoryboardShot::getDialogue, entity.getDialogue())
                .set(ScribeStoryboardShot::getSpeakerId, entity.getSpeakerId())
                .set(ScribeStoryboardShot::getVoiceMode, entity.getVoiceMode())
                .set(ScribeStoryboardShot::getSfx, entity.getSfx())
                .set(ScribeStoryboardShot::getImagePrompt, entity.getImagePrompt())
                .set(ScribeStoryboardShot::getVideoPrompt, entity.getVideoPrompt())
                .set(ScribeStoryboardShot::getVideoConfig, entity.getVideoConfig())
                .set(ScribeStoryboardShot::getStatus, entity.getStatus())
                .set(ScribeStoryboardShot::getTakes, entity.getTakes());
    }

    /**
     * 规范化角色造型绑定列表：过滤空角色ID并去重
     *
     * @param raw 原始绑定列表
     * @return 规范化后的列表
     */
    private List<ShotCharacterBindingDTO> normalizeBindings(List<ShotCharacterBindingDTO> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        Map<String, ShotCharacterBindingDTO> dedup = new LinkedHashMap<>();
        for (ShotCharacterBindingDTO item : raw) {
            if (item == null || item.getCharacterId() == null) {
                continue;
            }
            ShotCharacterBindingDTO clean = new ShotCharacterBindingDTO();
            clean.setCharacterId(item.getCharacterId());
            clean.setGroupId(trimToNull(item.getGroupId()));
            dedup.put(clean.getCharacterId() + ":" + (clean.getGroupId() == null ? "" : clean.getGroupId()), clean);
        }
        return new ArrayList<>(dedup.values());
    }

    /**
     * 规范化抽卡版本池：补齐版本ID与素材类型，将站内签名直链还原为原存库 DataURI，并确保非空时有且仅有一条选定入片
     *
     * @param workId             作品ID
     * @param raw                原始抽卡池列表
     * @param existingTakeUrls   本集既有抽卡原地址索引
     * @param crossShotTakeCache 跨集镜头抽卡缓存
     * @return 规范化后的抽卡池
     */
    private List<ShotTakeDTO> normalizeTakes(Long workId,
                                             List<ShotTakeDTO> raw,
                                             Map<String, String> existingTakeUrls,
                                             Map<Long, Map<String, String>> crossShotTakeCache) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<ShotTakeDTO> result = new ArrayList<>(raw.size());
        Map<String, Boolean> selectedBySlot = new HashMap<>();
        for (int i = 0; i < raw.size(); i++) {
            ShotTakeDTO item = raw.get(i);
            if (item == null || (!StringUtils.hasText(item.getImageUrl()) && !StringUtils.hasText(item.getVideoUrl()))) {
                continue;
            }
            String defaultKind = StringUtils.hasText(item.getVideoUrl()) ? "video" : "keyframe";
            String kind = requireVocab(item.getKind(), StoryboardVocab.TAKE_KINDS, defaultKind, "抽卡素材类型");
            String slotGroup = StoryboardVocab.resolveTakeSlotGroup(kind);
            boolean alreadySelected = Boolean.TRUE.equals(selectedBySlot.get(slotGroup));
            boolean selected = Boolean.TRUE.equals(item.getSelected()) && !alreadySelected;
            if (selected) {
                selectedBySlot.put(slotGroup, Boolean.TRUE);
            }

            String restoredImageUrl = restoreSignedTakeUrl(
                    workId, trimToNull(item.getImageUrl()), existingTakeUrls, crossShotTakeCache);

            ShotTakeDTO clean = new ShotTakeDTO();
            clean.setId(StringUtils.hasText(item.getId())
                    ? item.getId().trim()
                    : "take-" + UUID.randomUUID().toString().substring(0, 8));
            clean.setLabel(StringUtils.hasText(item.getLabel())
                    ? item.getLabel().trim()
                    : "Take " + String.format("%02d", i + 1));
            clean.setKind(kind);
            clean.setImageUrl(restoredImageUrl);
            clean.setVideoUrl(trimToNull(item.getVideoUrl()));
            clean.setModel(trimToNull(item.getModel()));
            clean.setSeed(trimToNull(item.getSeed()));
            clean.setNote(trimToNull(item.getNote()));
            clean.setSelected(selected);
            clean.setCreateTime(StringUtils.hasText(item.getCreateTime())
                    ? item.getCreateTime().trim()
                    : LocalDateTime.now().toString());
            result.add(clean);
        }
        // 主槽位（keyframe/video）非空时保底选中第一条，若全为辅助槽位且未选中则选首条
        if (!result.isEmpty() && !Boolean.TRUE.equals(selectedBySlot.get("primary"))) {
            result.stream()
                    .filter(t -> "primary".equals(StoryboardVocab.resolveTakeSlotGroup(t.getKind())))
                    .findFirst()
                    .ifPresent(firstPrimary -> firstPrimary.setSelected(true));
        }
        if (!result.isEmpty() && result.stream().noneMatch(t -> Boolean.TRUE.equals(t.getSelected()))) {
            result.getFirst().setSelected(true);
        }
        return result;
    }

    /**
     * 将单条镜头抽卡记录中的原始地址建立索引，供回写时无感还原站内签名直链
     *
     * @param shot   既有镜头实体
     * @param target 索引映射（key 为 shotId:takeId）
     */
    private void indexShotTakeUrls(ScribeStoryboardShot shot, Map<String, String> target) {
        if (shot == null || shot.getId() == null || !StringUtils.hasText(shot.getTakes())) {
            return;
        }
        List<ShotTakeDTO> takes = JsonLists.readObjects(shot.getTakes(), TAKE_LIST);
        for (ShotTakeDTO take : takes) {
            if (take != null && StringUtils.hasText(take.getId()) && StringUtils.hasText(take.getImageUrl())) {
                target.put(shot.getId() + ":" + take.getId().trim(), take.getImageUrl());
            }
        }
    }

    /**
     * 若前端或 MCP 回传的地址是站内分镜首帧签名直链，则验签并还原为数据库内原始图片地址，防止覆盖丢失原图
     *
     * @param workId             当前作品ID（跨集还原时做同作品隔离校验）
     * @param imageUrl           入参图片地址
     * @param existingTakeUrls   本集既有抽卡原地址索引
     * @param crossShotTakeCache 跨集同作品镜头缓存
     * @return 还原后的持久化图片地址
     */
    private String restoreSignedTakeUrl(Long workId,
                                        String imageUrl,
                                        Map<String, String> existingTakeUrls,
                                        Map<Long, Map<String, String>> crossShotTakeCache) {
        if (!StringUtils.hasText(imageUrl) || mediaSigner == null) {
            return imageUrl;
        }
        ScribeMediaSigner.ShotTakeRef ref = mediaSigner.extractVerifiedShotTake(imageUrl);
        if (ref == null) {
            return imageUrl;
        }
        String localKey = ref.shotId() + ":" + ref.takeId();
        String localFound = existingTakeUrls.get(localKey);
        if (StringUtils.hasText(localFound)) {
            return localFound;
        }
        Map<String, String> crossTakes = crossShotTakeCache.computeIfAbsent(ref.shotId(), sid -> {
            ScribeStoryboardShot other = shotMapper.selectOne(new LambdaQueryWrapper<ScribeStoryboardShot>()
                    .eq(ScribeStoryboardShot::getId, sid)
                    .eq(ScribeStoryboardShot::getWorkId, workId));
            Map<String, String> map = new HashMap<>();
            if (other != null && StringUtils.hasText(other.getTakes())) {
                for (ShotTakeDTO t : JsonLists.readObjects(other.getTakes(), TAKE_LIST)) {
                    if (t != null && StringUtils.hasText(t.getId()) && StringUtils.hasText(t.getImageUrl())) {
                        map.put(t.getId().trim(), t.getImageUrl());
                    }
                }
            }
            return map;
        });
        String crossFound = crossTakes.get(ref.takeId());
        return StringUtils.hasText(crossFound) ? crossFound : imageUrl;
    }

    /**
     * 判断既有镜头与待写入实体在全部持久化业务字段上是否完全一致，一致则跳过冗余 UPDATE
     *
     * @param existing 数据库既有实体
     * @param incoming 规范化后的待写入实体
     * @return true 表示无任何字段变化
     */
    private static boolean isShotUnchanged(ScribeStoryboardShot existing, ScribeStoryboardShot incoming) {
        return Objects.equals(existing.getSortOrder(), incoming.getSortOrder())
                && Objects.equals(existing.getDurationSec(), incoming.getDurationSec())
                && Objects.equals(existing.getShotSize(), incoming.getShotSize())
                && Objects.equals(existing.getCameraMove(), incoming.getCameraMove())
                && Objects.equals(existing.getCameraAngle(), incoming.getCameraAngle())
                && Objects.equals(existing.getContinuity(), incoming.getContinuity())
                && Objects.equals(existing.getTransitionNote(), incoming.getTransitionNote())
                && Objects.equals(existing.getSourceChapterId(), incoming.getSourceChapterId())
                && Objects.equals(existing.getSourceParagraphs(), incoming.getSourceParagraphs())
                && Objects.equals(existing.getSourceQuote(), incoming.getSourceQuote())
                && Objects.equals(existing.getTimelineEventId(), incoming.getTimelineEventId())
                && Objects.equals(existing.getBeatType(), incoming.getBeatType())
                && Objects.equals(existing.getTension(), incoming.getTension())
                && Objects.equals(existing.getCharacterBindings(), incoming.getCharacterBindings())
                && Objects.equals(existing.getLocationId(), incoming.getLocationId())
                && Objects.equals(existing.getLocationGroupId(), incoming.getLocationGroupId())
                && Objects.equals(existing.getItemIds(), incoming.getItemIds())
                && Objects.equals(existing.getVisualAction(), incoming.getVisualAction())
                && Objects.equals(existing.getDialogue(), incoming.getDialogue())
                && Objects.equals(existing.getSpeakerId(), incoming.getSpeakerId())
                && Objects.equals(existing.getVoiceMode(), incoming.getVoiceMode())
                && Objects.equals(existing.getSfx(), incoming.getSfx())
                && Objects.equals(existing.getImagePrompt(), incoming.getImagePrompt())
                && Objects.equals(existing.getVideoPrompt(), incoming.getVideoPrompt())
                && Objects.equals(existing.getVideoConfig(), incoming.getVideoConfig())
                && Objects.equals(existing.getStatus(), incoming.getStatus())
                && Objects.equals(existing.getTakes(), incoming.getTakes());
    }

    /**
     * 校验受控词表取值，缺省时回退默认值
     *
     * @param value        待校验原始值
     * @param allowed      合法取值集合
     * @param defaultValue 空值时的默认取值
     * @param fieldLabel   字段中文名称（用于错误提示）
     * @return 校验后的词条编码
     */
    private static String requireVocab(String value, Set<String> allowed, String defaultValue, String fieldLabel) {
        if (!StringUtils.hasText(value)) {
            return defaultValue;
        }
        String trimmed = value.trim();
        if (!allowed.contains(trimmed)) {
            throw new BizException(HttpStatus.BAD_REQUEST, fieldLabel + "取值不合法");
        }
        return trimmed;
    }

    /**
     * 批量校验改编来源章节均归属当前作品
     *
     * @param workId     作品ID
     * @param chapterIds 章节ID列表
     */
    private void ensureChaptersOwned(Long workId, List<Long> chapterIds) {
        if (chapterIds == null || chapterIds.isEmpty()) {
            return;
        }
        Long count = chapterMapper.selectCount(new LambdaQueryWrapper<ScribeChapter>()
                .eq(ScribeChapter::getWorkId, workId)
                .in(ScribeChapter::getId, chapterIds));
        if (count == null || count < chapterIds.size()) {
            log.warn("分镜集关联章节不存在或跨作品, workId={}, expectedCount={}, actualCount={}",
                    workId, chapterIds.size(), count);
            throw new BizException(HttpStatus.NOT_FOUND, "关联章节不存在或不属于当前作品");
        }
    }

    /**
     * 批量校验关联时间线事件均归属当前作品
     *
     * @param workId      作品ID
     * @param timelineIds 时间线事件ID列表
     */
    private void ensureTimelineEventsOwned(Long workId, List<Long> timelineIds) {
        if (timelineIds == null || timelineIds.isEmpty()) {
            return;
        }
        Long count = timelineMapper.selectCount(new LambdaQueryWrapper<ScribeTimelineEvent>()
                .eq(ScribeTimelineEvent::getWorkId, workId)
                .in(ScribeTimelineEvent::getId, timelineIds));
        if (count == null || count < timelineIds.size()) {
            log.warn("分镜集关联时间线事件不存在或跨作品, workId={}, expectedCount={}, actualCount={}",
                    workId, timelineIds.size(), count);
            throw new BizException(HttpStatus.NOT_FOUND, "关联时间线事件不存在或不属于当前作品");
        }
    }

    /**
     * 校验分镜集归属当前作者作品
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     * @return 分镜集实体
     */
    private ScribeStoryboardEpisode requireOwnedEpisode(Long workId, Long episodeId) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        ScribeStoryboardEpisode episode = episodeId == null ? null : episodeMapper.selectOne(
                new LambdaQueryWrapper<ScribeStoryboardEpisode>()
                        .eq(ScribeStoryboardEpisode::getId, episodeId)
                        .eq(ScribeStoryboardEpisode::getWorkId, work.getId()));
        if (episode == null) {
            log.warn("短剧分镜集不存在或无权访问, workId={}, episodeId={}", work.getId(), episodeId);
            throw new BizException(HttpStatus.NOT_FOUND, "分镜集不存在");
        }
        return episode;
    }

    /**
     * 查询单集下有序镜头实体列表
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     * @return 有序镜头列表
     */
    private List<ScribeStoryboardShot> queryEpisodeShots(Long workId, Long episodeId) {
        return shotMapper.selectList(new LambdaQueryWrapper<ScribeStoryboardShot>()
                .eq(ScribeStoryboardShot::getWorkId, workId)
                .eq(ScribeStoryboardShot::getEpisodeId, episodeId)
                .orderByAsc(ScribeStoryboardShot::getSortOrder)
                .orderByAsc(ScribeStoryboardShot::getId));
    }

    /**
     * 重新加载完整分镜集视图
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     * @return 分镜集视图
     */
    private StoryboardEpisodeVO loadEpisodeVO(Long workId, Long episodeId) {
        ScribeStoryboardEpisode ep = episodeMapper.selectById(episodeId);
        if (ep == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "分镜集不存在");
        }
        return toEpisodeVO(ep, queryEpisodeShots(workId, episodeId));
    }

    /**
     * 将分镜集实体与有序镜头实体转换为完整响应视图
     *
     * @param ep    分镜集实体
     * @param shots 镜头实体列表
     * @return 分镜集响应视图
     */
    private StoryboardEpisodeVO toEpisodeVO(ScribeStoryboardEpisode ep, List<ScribeStoryboardShot> shots) {
        StoryboardEpisodeVO vo = buildEpisodeBaseVO(ep);
        List<StoryboardShotVO> shotVos = shots.stream().map(this::toShotVO).toList();
        int totalSec = shots.stream()
                .map(ScribeStoryboardShot::getDurationSec)
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .sum();
        vo.setShots(shotVos);
        vo.setShotCount(shotVos.size());
        vo.setTotalDurationSec(totalSec);
        vo.setShotsLoaded(true);
        return vo;
    }

    /**
     * 将分镜集实体与聚合统计转换为精简摘要视图（不含镜头明细）
     *
     * @param ep    分镜集实体
     * @param stats 镜头数与累计时长聚合统计（可为空）
     * @return 精简分镜集视图
     */
    private StoryboardEpisodeVO toEpisodeSummaryVO(ScribeStoryboardEpisode ep, EpisodeShotStatsDTO stats) {
        StoryboardEpisodeVO vo = buildEpisodeBaseVO(ep);
        vo.setShots(List.of());
        vo.setShotCount(stats != null && stats.getShotCount() != null ? stats.getShotCount() : 0);
        vo.setTotalDurationSec(stats != null && stats.getTotalDurationSec() != null ? stats.getTotalDurationSec() : 0);
        vo.setShotsLoaded(false);
        return vo;
    }

    /**
     * 填充所有分镜集视图共用的基础元数据字段
     *
     * @param ep 分镜集实体
     * @return 基础分镜集视图
     */
    private StoryboardEpisodeVO buildEpisodeBaseVO(ScribeStoryboardEpisode ep) {
        StoryboardEpisodeVO vo = new StoryboardEpisodeVO();
        vo.setId(ep.getId() != null ? String.valueOf(ep.getId()) : null);
        vo.setWorkId(ep.getWorkId());
        vo.setEpisodeNo(ep.getEpisodeNo());
        vo.setTitle(ep.getTitle());
        vo.setChapterIds(JsonLists.readLongs(ep.getChapterIds()));
        vo.setTimelineEventIds(JsonLists.readLongs(ep.getTimelineEventIds()));
        vo.setAspectRatio(ep.getAspectRatio());
        vo.setTargetDurationSec(ep.getTargetDurationSec());
        vo.setHook(ep.getHook());
        vo.setClimax(ep.getClimax());
        vo.setCliffhanger(ep.getCliffhanger());
        vo.setFinalVideoUrl(ep.getFinalVideoUrl());
        vo.setFinalVideoDurationSec(ep.getFinalVideoDurationSec());
        vo.setFinalVideoUpdatedAt(ep.getFinalVideoUpdatedAt());
        vo.setUpdateTime(ep.getUpdateTime());
        return vo;
    }

    /**
     * 将单镜实体转换为响应视图，并将抽卡池中的 DataURI 首帧转为可缓存的签名直链
     *
     * @param shot 镜头实体
     * @return 镜头响应视图
     */
    private StoryboardShotVO toShotVO(ScribeStoryboardShot shot) {
        StoryboardShotVO vo = new StoryboardShotVO();
        vo.setId(shot.getId() != null ? String.valueOf(shot.getId()) : null);
        vo.setSortOrder(shot.getSortOrder());
        vo.setDurationSec(shot.getDurationSec());
        vo.setShotSize(shot.getShotSize());
        vo.setCameraMove(shot.getCameraMove());
        vo.setCameraAngle(shot.getCameraAngle());
        vo.setContinuity(shot.getContinuity());
        vo.setTransitionNote(shot.getTransitionNote());
        vo.setSourceChapterId(shot.getSourceChapterId());
        vo.setSourceParagraphs(JsonLists.readInts(shot.getSourceParagraphs()));
        vo.setSourceQuote(shot.getSourceQuote());
        vo.setTimelineEventId(shot.getTimelineEventId());
        vo.setBeatType(shot.getBeatType());
        vo.setTension(shot.getTension());
        vo.setCharacterBindings(JsonLists.readObjects(shot.getCharacterBindings(), BINDING_LIST));
        vo.setLocationId(shot.getLocationId());
        vo.setLocationGroupId(shot.getLocationGroupId());
        vo.setItemIds(JsonLists.readLongs(shot.getItemIds()));
        vo.setVisualAction(shot.getVisualAction() != null ? shot.getVisualAction() : "");
        vo.setDialogue(shot.getDialogue());
        vo.setSpeakerId(shot.getSpeakerId());
        vo.setVoiceMode(shot.getVoiceMode());
        vo.setSfx(shot.getSfx());
        vo.setImagePrompt(shot.getImagePrompt());
        vo.setVideoPrompt(shot.getVideoPrompt());
        vo.setVideoConfig(JsonLists.readObject(shot.getVideoConfig(), ShotVideoConfigDTO.class));
        vo.setStatus(shot.getStatus());
        vo.setTakes(rewriteDataUriTakesForDisplay(shot.getId(), JsonLists.readObjects(shot.getTakes(), TAKE_LIST)));
        vo.setUpdateTime(shot.getUpdateTime());
        return vo;
    }

    /**
     * 将抽卡版本池内的内联 Base64 DataURI 首帧替换为带 HMAC 签名的轻量可缓存二进制直链，避免列表 JSON 膨胀至数十 MB
     *
     * @param shotId 镜头主键ID
     * @param takes  抽卡版本列表
     * @return 替换后的抽卡版本列表
     */
    private List<ShotTakeDTO> rewriteDataUriTakesForDisplay(Long shotId, List<ShotTakeDTO> takes) {
        if (shotId == null || mediaSigner == null || takes == null || takes.isEmpty()) {
            return takes;
        }
        for (ShotTakeDTO take : takes) {
            if (take == null || !StringUtils.hasText(take.getId()) || !StringUtils.hasText(take.getImageUrl())) {
                continue;
            }
            if (take.getImageUrl().trim().startsWith("data:")) {
                take.setImageUrl(mediaSigner.shotTakeUrl(shotId, take.getId().trim()));
            }
        }
        return takes;
    }

    /**
     * 将纯正整数字符串解析为 Long，非法或临时前端ID返回 null
     *
     * @param raw 原始字符串ID
     * @return 正整数主键或 null
     */
    private static Long parsePositiveLong(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String trimmed = raw.trim();
        for (int i = 0; i < trimmed.length(); i++) {
            if (!Character.isDigit(trimmed.charAt(i))) {
                return null;
            }
        }
        try {
            long val = Long.parseLong(trimmed);
            return val > 0 ? val : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /**
     * 规范化单镜图生视频控速与防漂移配置（全空时返回 null 避免存冗余 JSON）
     *
     * @param raw 原始配置对象
     * @return 清洗后的配置对象或 null
     */
    private static ShotVideoConfigDTO normalizeVideoConfig(ShotVideoConfigDTO raw) {
        if (raw == null) {
            return null;
        }
        String mode = trimToNull(raw.getMode());
        String speed = trimToNull(raw.getSpeed());
        String promptLang = trimToNull(raw.getPromptLang());
        String anchor = trimToNull(raw.getStabilityAnchor());
        Double motionStrength = raw.getMotionStrength();
        Double imageFidelity = raw.getImageFidelity();
        Boolean attachCastingRefs = raw.getAttachCastingRefs();
        if (mode == null && speed == null && promptLang == null && anchor == null
                && motionStrength == null && imageFidelity == null && attachCastingRefs == null) {
            return null;
        }
        ShotVideoConfigDTO clean = new ShotVideoConfigDTO();
        clean.setMode(mode != null ? mode : "i2v");
        clean.setSpeed(speed != null ? speed : "slow");
        clean.setMotionStrength(motionStrength != null ? Math.max(0.1, Math.min(1.0, motionStrength)) : 0.35);
        clean.setImageFidelity(imageFidelity != null ? Math.max(0.1, Math.min(1.0, imageFidelity)) : 0.85);
        clean.setPromptLang(promptLang != null ? promptLang : "auto");
        clean.setStabilityAnchor(anchor);
        clean.setAttachCastingRefs(attachCastingRefs != null ? attachCastingRefs : Boolean.TRUE);
        return clean;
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
