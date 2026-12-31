package com.nebula.scribe.mcp.service;

import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.ChapterCreateRequest;
import com.nebula.scribe.dto.ChapterSaveRequest;
import com.nebula.scribe.dto.CharacterVoiceSaveRequest;
import com.nebula.scribe.dto.LoreRelationSaveRequest;
import com.nebula.scribe.dto.LoreSaveRequest;
import com.nebula.scribe.dto.ShotTakeDTO;
import com.nebula.scribe.dto.ShotVideoConfigDTO;
import com.nebula.scribe.dto.StoryboardShotsSaveRequest;
import com.nebula.scribe.dto.TimelineEventSaveRequest;
import com.nebula.scribe.dto.VolumeSaveRequest;
import com.nebula.scribe.enums.ShotStatus;
import com.nebula.scribe.enums.StoryboardVocab;
import com.nebula.scribe.mcp.dto.PlotPackageUploadRequest;
import com.nebula.scribe.service.ScribeCastingService;
import com.nebula.scribe.service.ScribeChapterService;
import com.nebula.scribe.service.ScribeLoreService;
import com.nebula.scribe.service.ScribeRelationService;
import com.nebula.scribe.service.ScribeStoryboardService;
import com.nebula.scribe.service.ScribeTimelineService;
import com.nebula.scribe.service.ScribeVolumeService;
import com.nebula.scribe.service.ScribeWorkService;
import com.nebula.scribe.vo.ChapterDetailVO;
import com.nebula.scribe.vo.ChapterListVO;
import com.nebula.scribe.vo.LoreEntryVO;
import com.nebula.scribe.vo.StoryboardEpisodeVO;
import com.nebula.scribe.vo.StoryboardShotVO;
import com.nebula.scribe.vo.VolumeVO;
import com.nebula.scribe.vo.WorkListVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 写作台 MCP 复合事务编排服务
 * 1. 承接本地 AI 一键上传完整剧情包（作品/分卷/章节/设定/关系网/时间线/画风/音色）并在单事务内完成名称到 ID 解析
 * 2. 提供批量上传章节正文与单镜精准回写抽卡版本（Take）的事务安全操作
 *
 * @date: 2026-12-26 17:52:00
 * @author xiangqian
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScribeMcpPlotService {

    /**
     * 作品服务
     */
    private final ScribeWorkService workService;

    /**
     * 分卷服务
     */
    private final ScribeVolumeService volumeService;

    /**
     * 章节服务
     */
    private final ScribeChapterService chapterService;

    /**
     * 设定库服务
     */
    private final ScribeLoreService loreService;

    /**
     * 设定关系网服务
     */
    private final ScribeRelationService relationService;

    /**
     * 剧情时间线服务
     */
    private final ScribeTimelineService timelineService;

    /**
     * 视觉定妆与画风音色服务
     */
    private final ScribeCastingService castingService;

    /**
     * 分镜台服务
     */
    private final ScribeStoryboardService storyboardService;

    /**
     * 在单事务内一键上传完整剧情包，返回生成的全部 ID 映射与告警提示
     *
     * @param req 剧情包上传请求对象
     * @return 结构化导入回执
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> uploadPlotPackage(PlotPackageUploadRequest req) {
        if (req == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "剧情包请求体不能为空");
        }
        boolean overwrite = Boolean.TRUE.equals(req.getOverwriteExisting());
        List<String> warnings = new ArrayList<>();

        Long workId = req.getWorkId();
        boolean createdNewWork = false;
        String workTitle;
        if (workId == null) {
            if (req.getWork() == null || !StringUtils.hasText(req.getWork().getTitle())) {
                throw new BizException(HttpStatus.BAD_REQUEST, "未传入 workId 时必须提供新作品信息（work.title）");
            }
            WorkListVO created = workService.create(req.getWork());
            workId = created.getId();
            workTitle = created.getTitle();
            createdNewWork = true;
        } else {
            workTitle = workService.detail(workId).getTitle();
        }

        // 建立既有章节标题与设定名称索引，支持按名称增量引用或覆盖
        Map<String, Long> chapterIdByTitle = new LinkedHashMap<>();
        for (ChapterListVO existing : chapterService.list(workId)) {
            if (StringUtils.hasText(existing.getTitle())) {
                chapterIdByTitle.putIfAbsent(existing.getTitle().trim(), existing.getId());
            }
        }
        Map<String, Long> loreIdByName = new LinkedHashMap<>();
        for (LoreEntryVO existing : loreService.list(workId, null)) {
            if (StringUtils.hasText(existing.getName())) {
                loreIdByName.put(existing.getName().trim(), existing.getId());
            }
        }

        List<String> createdVolumeIds = new ArrayList<>();
        int chaptersCreated = 0;
        int chaptersUpdated = 0;

        if (req.getVolumes() != null) {
            for (PlotPackageUploadRequest.VolumeUploadItem volItem : req.getVolumes()) {
                if (volItem == null) {
                    continue;
                }
                VolumeSaveRequest volReq = new VolumeSaveRequest();
                volReq.setTitle(volItem.getTitle());
                volReq.setSynopsis(volItem.getSynopsis());
                VolumeVO createdVol = volumeService.create(workId, volReq);
                createdVolumeIds.add(String.valueOf(createdVol.getId()));

                if (volItem.getChapters() != null) {
                    int[] delta = upsertChapters(workId, createdVol.getId(), volItem.getChapters(),
                            overwrite, chapterIdByTitle);
                    chaptersCreated += delta[0];
                    chaptersUpdated += delta[1];
                }
            }
        }

        if (req.getChapters() != null && !req.getChapters().isEmpty()) {
            int[] delta = upsertChapters(workId, null, req.getChapters(), overwrite, chapterIdByTitle);
            chaptersCreated += delta[0];
            chaptersUpdated += delta[1];
        }

        int loreCreated = 0;
        int loreUpdated = 0;
        int loreReused = 0;
        if (req.getLore() != null) {
            for (PlotPackageUploadRequest.LoreUploadItem item : req.getLore()) {
                if (item == null || !StringUtils.hasText(item.getName())) {
                    continue;
                }
                String name = item.getName().trim();
                LoreSaveRequest saveReq = new LoreSaveRequest();
                saveReq.setKind(StringUtils.hasText(item.getKind()) ? item.getKind().trim() : "character");
                saveReq.setName(name);
                saveReq.setAliases(item.getAliases());
                saveReq.setSummary(item.getSummary());
                saveReq.setDetail(item.getDetail());
                saveReq.setTags(item.getTags());
                saveReq.setPinned(Boolean.TRUE.equals(item.getPinned()));

                Long existingId = loreIdByName.get(name);
                if (existingId != null) {
                    if (overwrite) {
                        loreService.update(workId, existingId, saveReq);
                        loreUpdated++;
                    } else {
                        loreReused++;
                    }
                } else {
                    LoreEntryVO createdLore = loreService.create(workId, saveReq);
                    loreIdByName.put(name, createdLore.getId());
                    loreCreated++;
                }
            }
        }

        int relationsCreated = 0;
        if (req.getRelations() != null) {
            for (PlotPackageUploadRequest.RelationUploadItem rel : req.getRelations()) {
                if (rel == null || !StringUtils.hasText(rel.getSourceName()) || !StringUtils.hasText(rel.getTargetName())) {
                    continue;
                }
                Long sourceId = loreIdByName.get(rel.getSourceName().trim());
                Long targetId = loreIdByName.get(rel.getTargetName().trim());
                if (sourceId == null || targetId == null) {
                    warnings.add("关系跳过（未找到对应设定名称）：" + rel.getSourceName() + " -> " + rel.getTargetName());
                    continue;
                }
                if (sourceId.equals(targetId)) {
                    warnings.add("关系跳过（源节点与目标节点相同）：" + rel.getSourceName());
                    continue;
                }
                LoreRelationSaveRequest relReq = new LoreRelationSaveRequest();
                relReq.setSourceId(sourceId);
                relReq.setTargetId(targetId);
                relReq.setLabel(StringUtils.hasText(rel.getLabel()) ? rel.getLabel().trim() : "关联");
                relReq.setCategory(StringUtils.hasText(rel.getCategory()) ? rel.getCategory().trim() : "other");
                relReq.setNote(rel.getNote());
                relationService.create(workId, relReq);
                relationsCreated++;
            }
        }

        int timelineCreated = 0;
        if (req.getTimeline() != null) {
            for (PlotPackageUploadRequest.TimelineUploadItem ev : req.getTimeline()) {
                if (ev == null || !StringUtils.hasText(ev.getTitle()) || !StringUtils.hasText(ev.getTimeLabel())) {
                    continue;
                }
                TimelineEventSaveRequest tlReq = new TimelineEventSaveRequest();
                tlReq.setTimeLabel(ev.getTimeLabel().trim());
                tlReq.setTitle(ev.getTitle().trim());
                tlReq.setSummary(ev.getSummary());
                tlReq.setTrack(StringUtils.hasText(ev.getTrack()) ? ev.getTrack().trim() : "main");
                if (StringUtils.hasText(ev.getChapterTitle())) {
                    Long matchedChapter = chapterIdByTitle.get(ev.getChapterTitle().trim());
                    if (matchedChapter != null) {
                        tlReq.setChapterId(matchedChapter);
                    } else {
                        warnings.add("时间线未匹配到章节标题：" + ev.getChapterTitle());
                    }
                }
                if (ev.getLoreNames() != null && !ev.getLoreNames().isEmpty()) {
                    List<Long> resolvedLoreIds = new ArrayList<>();
                    for (String ln : ev.getLoreNames()) {
                        if (!StringUtils.hasText(ln)) {
                            continue;
                        }
                        Long lid = loreIdByName.get(ln.trim());
                        if (lid != null) {
                            resolvedLoreIds.add(lid);
                        } else {
                            warnings.add("时间线「" + ev.getTitle() + "」未匹配到设定：" + ln);
                        }
                    }
                    tlReq.setLoreIds(resolvedLoreIds);
                }
                timelineService.create(workId, tlReq);
                timelineCreated++;
            }
        }

        boolean styleBibleSaved = false;
        if (req.getStyleBible() != null && StringUtils.hasText(req.getStyleBible().getStyle())) {
            if (!StringUtils.hasText(req.getStyleBible().getAspectRatio())) {
                req.getStyleBible().setAspectRatio("9:16");
            }
            castingService.saveStyleBible(workId, req.getStyleBible());
            styleBibleSaved = true;
        }

        int voicesSaved = 0;
        if (req.getVoices() != null) {
            for (PlotPackageUploadRequest.VoiceUploadItem voice : req.getVoices()) {
                if (voice == null || !StringUtils.hasText(voice.getCharacterName())
                        || !StringUtils.hasText(voice.getVoiceTone())) {
                    continue;
                }
                Long charId = loreIdByName.get(voice.getCharacterName().trim());
                if (charId == null) {
                    warnings.add("音色跳过（未找到对应角色设定）：" + voice.getCharacterName());
                    continue;
                }
                CharacterVoiceSaveRequest voiceReq = new CharacterVoiceSaveRequest();
                voiceReq.setVoiceTone(voice.getVoiceTone().trim());
                voiceReq.setSpeakingRate(voice.getSpeakingRate());
                voiceReq.setEmotionStyle(voice.getEmotionStyle());
                voiceReq.setTtsVoiceId(voice.getTtsVoiceId());
                voiceReq.setSampleNote(voice.getSampleNote());
                castingService.saveVoice(workId, charId, voiceReq);
                voicesSaved++;
            }
        }

        log.info("MCP 剧情包一键上传完成, workId={}, createdNewWork={}, volumes={}, chaptersCreated={}, chaptersUpdated={}, "
                        + "loreCreated={}, relations={}, timeline={}, voices={}",
                workId, createdNewWork, createdVolumeIds.size(), chaptersCreated, chaptersUpdated,
                loreCreated, relationsCreated, timelineCreated, voicesSaved);

        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("workId", String.valueOf(workId));
        receipt.put("workTitle", workTitle);
        receipt.put("createdNewWork", createdNewWork);
        receipt.put("createdVolumeIds", createdVolumeIds);
        receipt.put("chaptersCreated", chaptersCreated);
        receipt.put("chaptersUpdated", chaptersUpdated);
        receipt.put("chapterIdByTitle", toStringIdMap(chapterIdByTitle));
        receipt.put("loreCreated", loreCreated);
        receipt.put("loreUpdated", loreUpdated);
        receipt.put("loreReused", loreReused);
        receipt.put("loreIdByName", toStringIdMap(loreIdByName));
        receipt.put("relationsCreated", relationsCreated);
        receipt.put("timelineCreated", timelineCreated);
        receipt.put("styleBibleSaved", styleBibleSaved);
        receipt.put("voicesSaved", voicesSaved);
        receipt.put("warnings", warnings);
        receipt.put("previewPath", "/works/" + workId);
        return receipt;
    }

    /**
     * 批量上传多章正文到指定作品（可选指定分卷），支持按标题增量更新已有章节
     *
     * @param workId        目标作品ID
     * @param volumeId      可选目标分卷ID
     * @param chapters      待上传章节列表
     * @param updateByTitle 是否按同名标题更新已有章节
     * @return 批量上传回执
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> batchUploadChapters(Long workId,
                                                   Long volumeId,
                                                   List<PlotPackageUploadRequest.ChapterUploadItem> chapters,
                                                   boolean updateByTitle) {
        if (chapters == null || chapters.isEmpty()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "待上传章节列表不能为空");
        }
        Map<String, Long> chapterIdByTitle = new LinkedHashMap<>();
        for (ChapterListVO existing : chapterService.list(workId)) {
            if (StringUtils.hasText(existing.getTitle())) {
                chapterIdByTitle.putIfAbsent(existing.getTitle().trim(), existing.getId());
            }
        }
        int[] delta = upsertChapters(workId, volumeId, chapters, updateByTitle, chapterIdByTitle);
        log.info("MCP 批量上传章节完成, workId={}, volumeId={}, created={}, updated={}",
                workId, volumeId, delta[0], delta[1]);

        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("workId", String.valueOf(workId));
        receipt.put("chaptersCreated", delta[0]);
        receipt.put("chaptersUpdated", delta[1]);
        receipt.put("chapterIdByTitle", toStringIdMap(chapterIdByTitle));
        return receipt;
    }

    /**
     * 向指定分镜集的单个镜头精准追加一条首帧或视频抽卡版本（Take），避免整集重写
     *
     * @param workId     作品ID
     * @param episodeId  分镜集ID
     * @param shotId     目标镜头ID
     * @param take       待追加的抽卡版本对象
     * @param select     是否将该版本设为当前入片选定版
     * @param nextStatus 可选推进后的镜头状态（空则按素材类型自动推进）
     * @return 更新后的单镜视图
     */
    @Transactional(rollbackFor = Exception.class)
    public StoryboardShotVO appendShotTake(Long workId,
                                           Long episodeId,
                                           Long shotId,
                                           ShotTakeDTO take,
                                           boolean select,
                                           String nextStatus) {
        if (take == null || (!StringUtils.hasText(take.getImageUrl()) && !StringUtils.hasText(take.getVideoUrl()))) {
            throw new BizException(HttpStatus.BAD_REQUEST, "抽卡版本的图片地址（imageUrl）或视频地址（videoUrl）至少填写一项");
        }
        if (StringUtils.hasText(nextStatus) && !ShotStatus.isValid(nextStatus.trim())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "镜头状态取值不合法");
        }

        List<StoryboardEpisodeVO> episodes = storyboardService.listEpisodes(workId);
        StoryboardEpisodeVO targetEp = episodes.stream()
                .filter(ep -> String.valueOf(episodeId).equals(ep.getId()))
                .findFirst()
                .orElseThrow(() -> new BizException(HttpStatus.NOT_FOUND, "分镜集不存在"));

        String shotIdStr = String.valueOf(shotId);
        boolean matched = false;
        List<StoryboardShotsSaveRequest.StoryboardShotItem> nextItems = new ArrayList<>(targetEp.getShots().size());

        for (StoryboardShotVO shot : targetEp.getShots()) {
            StoryboardShotsSaveRequest.StoryboardShotItem item = toShotItem(shot);
            if (shotIdStr.equals(shot.getId())) {
                matched = true;
                List<ShotTakeDTO> takes = new ArrayList<>(shot.getTakes() != null ? shot.getTakes() : List.of());
                String inheritedPoster = takes.stream()
                        .filter(t -> Boolean.TRUE.equals(t.getSelected()) && StringUtils.hasText(t.getImageUrl()))
                        .map(ShotTakeDTO::getImageUrl)
                        .findFirst()
                        .orElseGet(() -> takes.stream()
                                .filter(t -> StringUtils.hasText(t.getImageUrl()))
                                .map(ShotTakeDTO::getImageUrl)
                                .findFirst()
                                .orElse(null));
                String defaultKind = StringUtils.hasText(take.getVideoUrl()) ? "video" : "keyframe";
                String resolvedKind = StringUtils.hasText(take.getKind()) ? take.getKind().trim() : defaultKind;
                String targetSlotGroup = StoryboardVocab.resolveTakeSlotGroup(resolvedKind);
                boolean hasSameSlotTake = takes.stream()
                        .anyMatch(t -> targetSlotGroup.equals(StoryboardVocab.resolveTakeSlotGroup(t.getKind())));
                if (select) {
                    // 仅取消同槽位分组的旧选中态，避免 3D 预演/深度图冲掉已选首帧或成片
                    takes.forEach(t -> {
                        if (targetSlotGroup.equals(StoryboardVocab.resolveTakeSlotGroup(t.getKind()))) {
                            t.setSelected(false);
                        }
                    });
                }
                ShotTakeDTO appended = new ShotTakeDTO();
                appended.setId(StringUtils.hasText(take.getId())
                        ? take.getId().trim()
                        : "take-" + UUID.randomUUID().toString().substring(0, 8));
                appended.setLabel(StringUtils.hasText(take.getLabel())
                        ? take.getLabel().trim()
                        : "Take " + String.format("%02d", takes.size() + 1));
                appended.setKind(resolvedKind);
                String resolvedImageUrl = StringUtils.hasText(take.getImageUrl())
                        ? take.getImageUrl().trim()
                        : ("video".equals(resolvedKind) ? inheritedPoster : null);
                appended.setImageUrl(resolvedImageUrl);
                appended.setVideoUrl(StringUtils.hasText(take.getVideoUrl()) ? take.getVideoUrl().trim() : null);
                appended.setModel(take.getModel());
                appended.setSeed(take.getSeed());
                appended.setNote(take.getNote());
                appended.setSelected(select || !hasSameSlotTake);
                appended.setCreateTime(StringUtils.hasText(take.getCreateTime())
                        ? take.getCreateTime().trim()
                        : LocalDateTime.now().toString());
                takes.add(appended);
                item.setTakes(takes);

                if (StringUtils.hasText(nextStatus)) {
                    item.setStatus(nextStatus.trim());
                } else if ("video".equals(appended.getKind())) {
                    item.setStatus(ShotStatus.VIDEO_READY.getCode());
                } else if ("keyframe".equals(appended.getKind()) && ShotStatus.DRAFT.getCode().equals(item.getStatus())) {
                    item.setStatus(ShotStatus.KEYFRAME_READY.getCode());
                }
            }
            nextItems.add(item);
        }

        if (!matched) {
            throw new BizException(HttpStatus.NOT_FOUND, "指定分镜集下未找到镜头ID: " + shotId);
        }

        StoryboardShotsSaveRequest saveReq = new StoryboardShotsSaveRequest();
        saveReq.setShots(nextItems);
        StoryboardEpisodeVO updatedEp = storyboardService.saveEpisodeShots(workId, episodeId, saveReq);

        log.info("MCP 单镜抽卡版本回写成功, workId={}, episodeId={}, shotId={}, select={}",
                workId, episodeId, shotId, select);
        return updatedEp.getShots().stream()
                .filter(s -> shotIdStr.equals(s.getId()))
                .findFirst()
                .orElseThrow(() -> new BizException(HttpStatus.NOT_FOUND, "镜头更新后读取失败"));
    }

    /**
     * 在指定分镜镜头的抽卡版本池（Takes）中切换当前入片主图/主视频版本（无需重写整集或重传素材）
     *
     * @param workId     作品ID
     * @param episodeId  分镜集ID
     * @param shotId     目标镜头ID
     * @param takeId     目标抽卡版本ID（与 takeIndex 二选一，优先使用）
     * @param takeIndex  目标抽卡版本序号（1-indexed，未传 takeId 时按序号定位）
     * @param nextStatus 可选同步推进的镜头状态（留空保持原状态）
     * @return 更新后的单镜视图
     */
    @Transactional(rollbackFor = Exception.class)
    public StoryboardShotVO selectShotTake(Long workId,
                                           Long episodeId,
                                           Long shotId,
                                           String takeId,
                                           Integer takeIndex,
                                           String nextStatus) {
        if (!StringUtils.hasText(takeId) && takeIndex == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请指定要切换的版本ID（takeId）或版本序号（takeIndex，从 1 开始）");
        }
        if (StringUtils.hasText(nextStatus) && !ShotStatus.isValid(nextStatus.trim())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "镜头状态取值不合法");
        }

        List<StoryboardEpisodeVO> episodes = storyboardService.listEpisodes(workId);
        StoryboardEpisodeVO targetEp = episodes.stream()
                .filter(ep -> String.valueOf(episodeId).equals(ep.getId()))
                .findFirst()
                .orElseThrow(() -> new BizException(HttpStatus.NOT_FOUND, "分镜集不存在"));

        String shotIdStr = String.valueOf(shotId);
        boolean matchedShot = false;
        String resolvedTakeId = null;
        List<StoryboardShotsSaveRequest.StoryboardShotItem> nextItems = new ArrayList<>(targetEp.getShots().size());

        for (StoryboardShotVO shot : targetEp.getShots()) {
            StoryboardShotsSaveRequest.StoryboardShotItem item = toShotItem(shot);
            if (shotIdStr.equals(shot.getId())) {
                matchedShot = true;
                List<ShotTakeDTO> takes = new ArrayList<>(shot.getTakes() != null ? shot.getTakes() : List.of());
                if (takes.isEmpty()) {
                    throw new BizException(HttpStatus.BAD_REQUEST, "该镜头当前没有任何抽卡版本可供切换");
                }
                int targetIdx = -1;
                if (StringUtils.hasText(takeId)) {
                    String expected = takeId.trim();
                    for (int i = 0; i < takes.size(); i++) {
                        if (expected.equals(takes.get(i).getId())) {
                            targetIdx = i;
                            break;
                        }
                    }
                    if (targetIdx == -1) {
                        throw new BizException(HttpStatus.NOT_FOUND, "镜头下未找到指定版本ID: " + expected);
                    }
                } else {
                    if (takeIndex < 1 || takeIndex > takes.size()) {
                        throw new BizException(HttpStatus.BAD_REQUEST,
                                "takeIndex 超出范围，当前镜头共有 " + takes.size() + " 个版本（有效范围 1~" + takes.size() + "）");
                    }
                    targetIdx = takeIndex - 1;
                }

                for (int i = 0; i < takes.size(); i++) {
                    ShotTakeDTO t = takes.get(i);
                    boolean isTarget = (i == targetIdx);
                    t.setSelected(isTarget);
                    if (isTarget) {
                        resolvedTakeId = t.getId();
                    }
                }
                item.setTakes(takes);
                if (StringUtils.hasText(nextStatus)) {
                    item.setStatus(nextStatus.trim());
                }
            }
            nextItems.add(item);
        }

        if (!matchedShot) {
            throw new BizException(HttpStatus.NOT_FOUND, "指定分镜集下未找到镜头ID: " + shotId);
        }

        StoryboardShotsSaveRequest saveReq = new StoryboardShotsSaveRequest();
        saveReq.setShots(nextItems);
        StoryboardEpisodeVO updatedEp = storyboardService.saveEpisodeShots(workId, episodeId, saveReq);

        log.info("MCP 切换分镜镜头主图/入片版本成功, workId={}, episodeId={}, shotId={}, selectedTakeId={}",
                workId, episodeId, shotId, resolvedTakeId);
        return updatedEp.getShots().stream()
                .filter(s -> shotIdStr.equals(s.getId()))
                .findFirst()
                .orElseThrow(() -> new BizException(HttpStatus.NOT_FOUND, "镜头更新后读取失败"));
    }

    /**
     * 精准更新单个分镜镜头的首帧生图提示词、图生视频提示词及控速防漂移配置（局部更新，未传字段保持原值）
     *
     * @param workId      作品ID
     * @param episodeId   分镜集ID
     * @param shotId      目标镜头ID
     * @param imagePrompt 可选首帧生图提示词（null 表示保持不变）
     * @param videoPrompt 可选图生视频提示词（null 表示保持不变）
     * @param videoConfig 可选控速与防漂移配置（null 表示保持不变；传入时与原配置按非空字段合并）
     * @return 更新后的单镜视图
     */
    @Transactional(rollbackFor = Exception.class)
    public StoryboardShotVO updateShotPrompts(Long workId,
                                              Long episodeId,
                                              Long shotId,
                                              String imagePrompt,
                                              String videoPrompt,
                                              ShotVideoConfigDTO videoConfig) {
        if (imagePrompt == null && videoPrompt == null && videoConfig == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请至少提供 imagePrompt、videoPrompt 或 videoConfig 之一");
        }
        List<StoryboardEpisodeVO> episodes = storyboardService.listEpisodes(workId);
        StoryboardEpisodeVO targetEp = episodes.stream()
                .filter(ep -> String.valueOf(episodeId).equals(ep.getId()))
                .findFirst()
                .orElseThrow(() -> new BizException(HttpStatus.NOT_FOUND, "分镜集不存在"));

        String shotIdStr = String.valueOf(shotId);
        boolean matchedShot = false;
        List<StoryboardShotsSaveRequest.StoryboardShotItem> nextItems = new ArrayList<>(targetEp.getShots().size());

        for (StoryboardShotVO shot : targetEp.getShots()) {
            StoryboardShotsSaveRequest.StoryboardShotItem item = toShotItem(shot);
            if (shotIdStr.equals(shot.getId())) {
                matchedShot = true;
                if (imagePrompt != null) {
                    item.setImagePrompt(imagePrompt);
                }
                if (videoPrompt != null) {
                    item.setVideoPrompt(videoPrompt);
                }
                if (videoConfig != null) {
                    item.setVideoConfig(mergeVideoConfig(shot.getVideoConfig(), videoConfig));
                }
            }
            nextItems.add(item);
        }

        if (!matchedShot) {
            throw new BizException(HttpStatus.NOT_FOUND, "指定分镜集下未找到镜头ID: " + shotId);
        }

        StoryboardShotsSaveRequest saveReq = new StoryboardShotsSaveRequest();
        saveReq.setShots(nextItems);
        StoryboardEpisodeVO updatedEp = storyboardService.saveEpisodeShots(workId, episodeId, saveReq);

        log.info("MCP 单镜提示词与控速配置更新成功, workId={}, episodeId={}, shotId={}, updatedImage={}, updatedVideo={}, updatedConfig={}",
                workId, episodeId, shotId, imagePrompt != null, videoPrompt != null, videoConfig != null);
        return updatedEp.getShots().stream()
                .filter(s -> shotIdStr.equals(s.getId()))
                .findFirst()
                .orElseThrow(() -> new BizException(HttpStatus.NOT_FOUND, "镜头更新后读取失败"));
    }

    /**
     * 按非空字段合并单镜视频控速配置，避免局部更新清空既有参数
     *
     * @param existing 原配置
     * @param incoming 新传入增量配置
     * @return 合并后的配置
     */
    private static ShotVideoConfigDTO mergeVideoConfig(ShotVideoConfigDTO existing, ShotVideoConfigDTO incoming) {
        ShotVideoConfigDTO merged = new ShotVideoConfigDTO();
        if (existing != null) {
            merged.setMode(existing.getMode());
            merged.setSpeed(existing.getSpeed());
            merged.setMotionStrength(existing.getMotionStrength());
            merged.setImageFidelity(existing.getImageFidelity());
            merged.setPromptLang(existing.getPromptLang());
            merged.setStabilityAnchor(existing.getStabilityAnchor());
            merged.setAttachCastingRefs(existing.getAttachCastingRefs());
        }
        if (incoming.getMode() != null) {
            merged.setMode(incoming.getMode());
        }
        if (incoming.getSpeed() != null) {
            merged.setSpeed(incoming.getSpeed());
        }
        if (incoming.getMotionStrength() != null) {
            merged.setMotionStrength(incoming.getMotionStrength());
        }
        if (incoming.getImageFidelity() != null) {
            merged.setImageFidelity(incoming.getImageFidelity());
        }
        if (incoming.getPromptLang() != null) {
            merged.setPromptLang(incoming.getPromptLang());
        }
        if (incoming.getStabilityAnchor() != null) {
            merged.setStabilityAnchor(incoming.getStabilityAnchor());
        }
        if (incoming.getAttachCastingRefs() != null) {
            merged.setAttachCastingRefs(incoming.getAttachCastingRefs());
        }
        return merged;
    }

    /**
     * 批量创建或按标题更新章节
     *
     * @param workId           作品ID
     * @param volumeId         可选所属卷ID
     * @param chapters         章节上传列表
     * @param updateByTitle    是否按标题覆盖更新既有章节
     * @param chapterIdByTitle 章节标题到 ID 索引表（会就地更新）
     * @return 长度为 2 的数组：[新增数, 更新数]
     */
    private int[] upsertChapters(Long workId,
                                 Long volumeId,
                                 List<PlotPackageUploadRequest.ChapterUploadItem> chapters,
                                 boolean updateByTitle,
                                 Map<String, Long> chapterIdByTitle) {
        int created = 0;
        int updated = 0;
        for (PlotPackageUploadRequest.ChapterUploadItem ch : chapters) {
            if (ch == null) {
                continue;
            }
            String title = StringUtils.hasText(ch.getTitle()) ? ch.getTitle().trim() : null;
            Long existingId = (updateByTitle && title != null) ? chapterIdByTitle.get(title) : null;

            if (existingId != null) {
                ChapterDetailVO current = chapterService.detail(workId, existingId);
                ChapterSaveRequest saveReq = new ChapterSaveRequest();
                saveReq.setTitle(title);
                saveReq.setSynopsis(ch.getSynopsis());
                saveReq.setStatus(StringUtils.hasText(ch.getStatus()) ? ch.getStatus().trim() : current.getStatus());
                saveReq.setContent(ch.getContent());
                saveReq.setRevision(current.getRevision());
                chapterService.save(workId, existingId, saveReq);
                updated++;
            } else {
                ChapterCreateRequest createReq = new ChapterCreateRequest();
                createReq.setTitle(title);
                createReq.setVolumeId(volumeId);
                ChapterDetailVO createdCh = chapterService.create(workId, createReq);

                boolean needSave = StringUtils.hasText(ch.getSynopsis())
                        || StringUtils.hasText(ch.getContent())
                        || StringUtils.hasText(ch.getStatus());
                if (needSave) {
                    ChapterSaveRequest saveReq = new ChapterSaveRequest();
                    saveReq.setSynopsis(ch.getSynopsis());
                    saveReq.setStatus(StringUtils.hasText(ch.getStatus()) ? ch.getStatus().trim() : "drafting");
                    saveReq.setContent(ch.getContent());
                    saveReq.setRevision(createdCh.getRevision());
                    chapterService.save(workId, createdCh.getId(), saveReq);
                }
                if (StringUtils.hasText(createdCh.getTitle())) {
                    chapterIdByTitle.put(createdCh.getTitle().trim(), createdCh.getId());
                }
                created++;
            }
        }
        return new int[]{created, updated};
    }

    /**
     * 将镜头视图转为保存请求项，保留所有原有字段
     *
     * @param shot 镜头视图
     * @return 镜头保存项
     */
    private static StoryboardShotsSaveRequest.StoryboardShotItem toShotItem(StoryboardShotVO shot) {
        StoryboardShotsSaveRequest.StoryboardShotItem item = new StoryboardShotsSaveRequest.StoryboardShotItem();
        item.setId(shot.getId());
        item.setSortOrder(shot.getSortOrder());
        item.setDurationSec(shot.getDurationSec());
        item.setShotSize(shot.getShotSize());
        item.setCameraMove(shot.getCameraMove());
        item.setCameraAngle(shot.getCameraAngle());
        item.setContinuity(shot.getContinuity());
        item.setTransitionNote(shot.getTransitionNote());
        item.setSourceChapterId(shot.getSourceChapterId());
        item.setSourceParagraphs(shot.getSourceParagraphs());
        item.setSourceQuote(shot.getSourceQuote());
        item.setTimelineEventId(shot.getTimelineEventId());
        item.setBeatType(shot.getBeatType());
        item.setTension(shot.getTension());
        item.setCharacterBindings(shot.getCharacterBindings());
        item.setLocationId(shot.getLocationId());
        item.setLocationGroupId(shot.getLocationGroupId());
        item.setItemIds(shot.getItemIds());
        item.setVisualAction(shot.getVisualAction());
        item.setDialogue(shot.getDialogue());
        item.setSpeakerId(shot.getSpeakerId());
        item.setVoiceMode(shot.getVoiceMode());
        item.setSfx(shot.getSfx());
        item.setImagePrompt(shot.getImagePrompt());
        item.setVideoPrompt(shot.getVideoPrompt());
        item.setVideoConfig(shot.getVideoConfig());
        item.setStatus(shot.getStatus());
        item.setTakes(shot.getTakes());
        return item;
    }

    /**
     * 将名称到 Long ID 的映射转换为字符串值映射，避免前端与大模型精度丢失
     *
     * @param source 原始映射
     * @return 字符串值映射
     */
    private static Map<String, String> toStringIdMap(Map<String, Long> source) {
        Map<String, String> out = new LinkedHashMap<>(source.size());
        source.forEach((k, v) -> out.put(k, String.valueOf(v)));
        return out;
    }
}
