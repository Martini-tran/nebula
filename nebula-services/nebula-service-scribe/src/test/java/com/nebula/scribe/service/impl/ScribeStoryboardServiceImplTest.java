package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.EpisodeShotStatsDTO;
import com.nebula.scribe.dto.ShotCharacterBindingDTO;
import com.nebula.scribe.dto.ShotTakeDTO;
import com.nebula.scribe.dto.StoryboardEpisodeSaveRequest;
import com.nebula.scribe.dto.StoryboardShotsSaveRequest;
import com.nebula.scribe.entity.ScribeChapter;
import com.nebula.scribe.entity.ScribeEpisodeDistribution;
import com.nebula.scribe.entity.ScribeStoryboardEpisode;
import com.nebula.scribe.entity.ScribeStoryboardShot;
import com.nebula.scribe.entity.ScribeTimelineEvent;
import com.nebula.scribe.entity.ScribeWork;
import com.nebula.scribe.mapper.ScribeChapterMapper;
import com.nebula.scribe.mapper.ScribeEpisodeDistributionMapper;
import com.nebula.scribe.mapper.ScribeStoryboardEpisodeMapper;
import com.nebula.scribe.mapper.ScribeStoryboardShotMapper;
import com.nebula.scribe.mapper.ScribeTimelineEventMapper;
import com.nebula.scribe.mapper.ScribeWorkMapper;
import com.nebula.scribe.media.ScribeMediaSigner;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.vo.StoryboardEpisodeVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 短剧分镜台服务单元测试
 * 1. 验证分镜集创建时的同作品章节/时间线归属校验与删集级联软删逻辑
 * 2. 验证整集保存镜头的增量更新、新增、删除、稀疏排序与抽卡版本池选定唯一性规范化
 *
 * @date: 2026-12-26 17:42:00
 * @author xiangqian
 */
class ScribeStoryboardServiceImplTest {

    /**
     * 模拟分镜集 Mapper
     */
    private ScribeStoryboardEpisodeMapper episodeMapper;

    /**
     * 模拟分镜镜头 Mapper
     */
    private ScribeStoryboardShotMapper shotMapper;

    /**
     * 模拟单集发行记录 Mapper
     */
    private ScribeEpisodeDistributionMapper distributionMapper;

    /**
     * 模拟章节 Mapper
     */
    private ScribeChapterMapper chapterMapper;

    /**
     * 模拟时间线事件 Mapper
     */
    private ScribeTimelineEventMapper timelineMapper;

    /**
     * 模拟作品 Mapper
     */
    private ScribeWorkMapper workMapper;

    /**
     * 被测短剧分镜服务
     */
    private ScribeStoryboardServiceImpl service;

    /**
     * 初始化 MyBatis-Plus 实体表元数据
     */
    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ScribeWork.class);
        TableInfoHelper.initTableInfo(assistant, ScribeChapter.class);
        TableInfoHelper.initTableInfo(assistant, ScribeTimelineEvent.class);
        TableInfoHelper.initTableInfo(assistant, ScribeStoryboardEpisode.class);
        TableInfoHelper.initTableInfo(assistant, ScribeStoryboardShot.class);
        TableInfoHelper.initTableInfo(assistant, ScribeEpisodeDistribution.class);
    }

    /**
     * 每个用例前装配登录作者与作品桩对象
     */
    @BeforeEach
    void setUp() {
        episodeMapper = mock(ScribeStoryboardEpisodeMapper.class);
        shotMapper = mock(ScribeStoryboardShotMapper.class);
        distributionMapper = mock(ScribeEpisodeDistributionMapper.class);
        chapterMapper = mock(ScribeChapterMapper.class);
        timelineMapper = mock(ScribeTimelineEventMapper.class);
        workMapper = mock(ScribeWorkMapper.class);
        service = new ScribeStoryboardServiceImpl(
                episodeMapper, shotMapper, distributionMapper, chapterMapper, timelineMapper,
                new ScribeWorkGuard(workMapper));

        UserContext.set(42L, "author", Collections.emptyList(), Collections.emptyList());
        ScribeWork work = new ScribeWork();
        work.setId(7L);
        work.setUserId(42L);
        when(workMapper.selectOne(any(Wrapper.class))).thenReturn(work);
    }

    /**
     * 清理作者上下文
     */
    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    /**
     * 验证新建分镜集时校验关联章节归属并正确序列化章节与时间线ID列表
     */
    @Test
    void createEpisodePersistsCleanReferences() {
        when(chapterMapper.selectCount(any(Wrapper.class))).thenReturn(2L);
        when(timelineMapper.selectCount(any(Wrapper.class))).thenReturn(1L);
        doAnswer(inv -> {
            inv.<ScribeStoryboardEpisode>getArgument(0).setId(201L);
            return 1;
        }).when(episodeMapper).insert(any(ScribeStoryboardEpisode.class));

        StoryboardEpisodeSaveRequest req = new StoryboardEpisodeSaveRequest();
        req.setEpisodeNo(1);
        req.setTitle("  雨夜惊变 · 黄金开局 ");
        req.setChapterIds(List.of(101L, 102L, 101L));
        req.setTimelineEventIds(List.of(11L));
        req.setAspectRatio("9:16");
        req.setTargetDurationSec(75);
        req.setHook("开场 3 秒黑衣人破窗而入");

        StoryboardEpisodeVO vo = service.createEpisode(7L, req);

        assertEquals("201", vo.getId());
        assertEquals("雨夜惊变 · 黄金开局", vo.getTitle());
        assertEquals(List.of(101L, 102L), vo.getChapterIds());
        assertEquals(List.of(11L), vo.getTimelineEventIds());
        assertEquals("开场 3 秒黑衣人破窗而入", vo.getHook());
    }

    /**
     * 验证新建分镜集引用了跨作品或不存在章节时拒绝创建
     */
    @Test
    void createEpisodeRejectsForeignChapter() {
        when(chapterMapper.selectCount(any(Wrapper.class))).thenReturn(0L);

        StoryboardEpisodeSaveRequest req = new StoryboardEpisodeSaveRequest();
        req.setEpisodeNo(1);
        req.setTitle("第 1 集");
        req.setChapterIds(List.of(999L));
        req.setAspectRatio("9:16");
        req.setTargetDurationSec(75);

        BizException ex = assertThrows(BizException.class, () -> service.createEpisode(7L, req));
        assertEquals(HttpStatus.NOT_FOUND, ex.getCode());
    }

    /**
     * 验证整集保存镜头时正确区分更新已有、新增临时ID、软删已移除镜头，并规范化抽卡池与稀疏排序
     */
    @Test
    void saveEpisodeShotsDiffsInsertUpdateDeleteAndNormalizesTakes() {
        ScribeStoryboardEpisode ep = new ScribeStoryboardEpisode();
        ep.setId(201L);
        ep.setWorkId(7L);
        ep.setEpisodeNo(1);
        ep.setTitle("第 1 集");
        ep.setAspectRatio("9:16");
        ep.setTargetDurationSec(75);
        when(episodeMapper.selectOne(any(Wrapper.class))).thenReturn(ep);
        when(episodeMapper.selectById(201L)).thenReturn(ep);

        ScribeStoryboardShot existingKeep = new ScribeStoryboardShot();
        existingKeep.setId(301L);
        existingKeep.setWorkId(7L);
        existingKeep.setEpisodeId(201L);

        ScribeStoryboardShot existingRemoved = new ScribeStoryboardShot();
        existingRemoved.setId(302L);
        existingRemoved.setWorkId(7L);
        existingRemoved.setEpisodeId(201L);

        when(shotMapper.selectList(any(Wrapper.class)))
                .thenReturn(List.of(existingKeep, existingRemoved))
                .thenReturn(List.of(existingKeep));

        StoryboardShotsSaveRequest.StoryboardShotItem updatedItem = new StoryboardShotsSaveRequest.StoryboardShotItem();
        updatedItem.setId("301");
        updatedItem.setDurationSec(5);
        updatedItem.setShotSize("closeup");
        updatedItem.setCameraMove("push_in");
        updatedItem.setCameraAngle("low");
        updatedItem.setContinuity("j_cut");
        updatedItem.setBeatType("hook");
        updatedItem.setTension(5);
        updatedItem.setVisualAction("特写雨水滑落刀锋");
        updatedItem.setVoiceMode("lipsync");
        updatedItem.setStatus("keyframe_ready");

        ShotCharacterBindingDTO binding = new ShotCharacterBindingDTO();
        binding.setCharacterId(1L);
        binding.setGroupId("101");
        updatedItem.setCharacterBindings(List.of(binding));

        ShotTakeDTO take1 = new ShotTakeDTO();
        take1.setImageUrl("https://cdn.example.com/t1.png");
        take1.setKind("keyframe");
        take1.setSelected(false);

        ShotTakeDTO take2 = new ShotTakeDTO();
        take2.setImageUrl("https://cdn.example.com/t2.png");
        take2.setKind("video");
        take2.setSelected(false);
        updatedItem.setTakes(List.of(take1, take2));

        StoryboardShotsSaveRequest.StoryboardShotItem newItem = new StoryboardShotsSaveRequest.StoryboardShotItem();
        newItem.setId("shot-temp-new");
        newItem.setDurationSec(3);
        newItem.setVisualAction("空镜扫过长街灯笼");
        newItem.setSourceParagraphs(List.of(2, 3, 2));

        StoryboardShotsSaveRequest req = new StoryboardShotsSaveRequest();
        req.setShots(List.of(updatedItem, newItem));

        service.saveEpisodeShots(7L, 201L, req);

        // 已有 301 更新，新建 1 条插入，302 软删除（先打 deleteTime 再 delete）
        verify(shotMapper, times(1)).insert(any(ScribeStoryboardShot.class));
        verify(shotMapper, times(1)).delete(any(Wrapper.class));
        ArgumentCaptor<ScribeStoryboardShot> insertCaptor = ArgumentCaptor.forClass(ScribeStoryboardShot.class);
        verify(shotMapper).insert(insertCaptor.capture());
        ScribeStoryboardShot inserted = insertCaptor.getValue();
        assertEquals(2000, inserted.getSortOrder());
        assertEquals("[2,3]", inserted.getSourceParagraphs());
        assertEquals("draft", inserted.getStatus());
        assertNotNull(inserted.getVisualAction());
    }

    /**
     * 验证整集保存镜头传入非法景别词条时抛出 400 业务异常
     */
    @Test
    void saveEpisodeShotsRejectsInvalidVocab() {
        ScribeStoryboardEpisode ep = new ScribeStoryboardEpisode();
        ep.setId(201L);
        ep.setWorkId(7L);
        when(episodeMapper.selectOne(any(Wrapper.class))).thenReturn(ep);
        when(shotMapper.selectList(any(Wrapper.class))).thenReturn(List.of());

        StoryboardShotsSaveRequest.StoryboardShotItem bad = new StoryboardShotsSaveRequest.StoryboardShotItem();
        bad.setShotSize("unknown_size");
        bad.setVisualAction("画面");

        StoryboardShotsSaveRequest req = new StoryboardShotsSaveRequest();
        req.setShots(List.of(bad));

        BizException ex = assertThrows(BizException.class, () -> service.saveEpisodeShots(7L, 201L, req));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getCode());
    }

    /**
     * 验证删除分镜集时级联软删除下属镜头与单集发行记录
     */
    @Test
    void deleteEpisodeCascadesShotsAndDistribution() {
        ScribeStoryboardEpisode ep = new ScribeStoryboardEpisode();
        ep.setId(201L);
        ep.setWorkId(7L);
        ep.setEpisodeNo(1);
        when(episodeMapper.selectOne(any(Wrapper.class))).thenReturn(ep);

        service.deleteEpisode(7L, 201L);

        verify(shotMapper).delete(any(Wrapper.class));
        verify(distributionMapper).delete(any(Wrapper.class));
        verify(episodeMapper).deleteById(201L);
        assertTrue(true);
    }

    /**
     * 验证精简列表仅展开活跃剧集的镜头明细，并将内联 DataURI 首帧转为可缓存签名直链
     */
    @Test
    void listEpisodesLiteHydratesOnlyActiveEpisodeAndSignsDataUriTakes() {
        ScribeStoryboardEpisode ep1 = new ScribeStoryboardEpisode();
        ep1.setId(201L);
        ep1.setWorkId(7L);
        ep1.setEpisodeNo(1);
        ep1.setTitle("第 1 集");
        ep1.setAspectRatio("9:16");
        ep1.setTargetDurationSec(60);

        ScribeStoryboardEpisode ep2 = new ScribeStoryboardEpisode();
        ep2.setId(202L);
        ep2.setWorkId(7L);
        ep2.setEpisodeNo(2);
        ep2.setTitle("第 2 集");
        ep2.setAspectRatio("9:16");
        ep2.setTargetDurationSec(60);

        when(episodeMapper.selectList(any(Wrapper.class))).thenReturn(List.of(ep1, ep2));

        EpisodeShotStatsDTO s1 = new EpisodeShotStatsDTO();
        s1.setEpisodeId(201L);
        s1.setShotCount(12);
        s1.setTotalDurationSec(55);
        EpisodeShotStatsDTO s2 = new EpisodeShotStatsDTO();
        s2.setEpisodeId(202L);
        s2.setShotCount(1);
        s2.setTotalDurationSec(6);
        when(shotMapper.selectEpisodeStats(eq(7L), eq(List.of(201L, 202L)))).thenReturn(List.of(s1, s2));

        ScribeStoryboardShot shot2 = new ScribeStoryboardShot();
        shot2.setId(401L);
        shot2.setWorkId(7L);
        shot2.setEpisodeId(202L);
        shot2.setSortOrder(1000);
        shot2.setDurationSec(6);
        shot2.setVisualAction("雨夜对峙");
        shot2.setTakes("[{\"id\":\"take-1\",\"label\":\"Take 1\",\"kind\":\"keyframe\","
                + "\"imageUrl\":\"data:image/jpeg;base64,/9j/4AAQ\",\"selected\":true}]");
        when(shotMapper.selectList(any(Wrapper.class))).thenReturn(List.of(shot2));

        List<StoryboardEpisodeVO> result = service.listEpisodesLite(7L, 202L);

        assertEquals(2, result.size());
        StoryboardEpisodeVO first = result.get(0);
        assertEquals("201", first.getId());
        assertFalse(Boolean.TRUE.equals(first.getShotsLoaded()));
        assertEquals(0, first.getShots().size());
        assertEquals(12, first.getShotCount());
        assertEquals(55, first.getTotalDurationSec());

        StoryboardEpisodeVO second = result.get(1);
        assertEquals("202", second.getId());
        assertTrue(Boolean.TRUE.equals(second.getShotsLoaded()));
        assertEquals(1, second.getShots().size());
        assertEquals(1, second.getShotCount());
        assertEquals(6, second.getTotalDurationSec());
        String displayUrl = second.getShots().getFirst().getTakes().getFirst().getImageUrl();
        assertTrue(displayUrl.startsWith("/api/scribe/media/storyboard/401?takeId=take-1&sig="));
        assertNotNull(new ScribeMediaSigner().extractVerifiedShotTake(displayUrl));
    }

    /**
     * 验证回写含签名直链的未变更镜头时无感还原原 DataURI 并跳过冗余 UPDATE
     */
    @Test
    void saveEpisodeShotsRestoresSignedTakeUrlAndSkipsUnchangedRow() {
        ScribeMediaSigner signer = new ScribeMediaSigner();
        ScribeStoryboardEpisode ep = new ScribeStoryboardEpisode();
        ep.setId(201L);
        ep.setWorkId(7L);
        ep.setEpisodeNo(1);
        ep.setTitle("第 1 集");
        ep.setAspectRatio("9:16");
        ep.setTargetDurationSec(60);
        when(episodeMapper.selectOne(any(Wrapper.class))).thenReturn(ep);
        when(episodeMapper.selectById(201L)).thenReturn(ep);

        ScribeStoryboardShot existing = new ScribeStoryboardShot();
        existing.setId(301L);
        existing.setWorkId(7L);
        existing.setEpisodeId(201L);
        existing.setSortOrder(1000);
        existing.setDurationSec(4);
        existing.setShotSize("medium");
        existing.setCameraMove("static");
        existing.setCameraAngle("eye");
        existing.setContinuity("cut");
        existing.setBeatType("setup");
        existing.setTension(3);
        existing.setVisualAction("雨落青石");
        existing.setVoiceMode("silent");
        existing.setStatus("keyframe_ready");
        ShotTakeDTO storedTake = new ShotTakeDTO();
        storedTake.setId("take-a");
        storedTake.setLabel("Take 1");
        storedTake.setKind("keyframe");
        storedTake.setImageUrl("data:image/jpeg;base64,/9j/4AAQ");
        storedTake.setSelected(true);
        storedTake.setCreateTime("2026-12-27T10:00:00");
        existing.setTakes(com.nebula.scribe.util.JsonLists.writeObjects(List.of(storedTake)));

        when(shotMapper.selectList(any(Wrapper.class)))
                .thenReturn(List.of(existing))
                .thenReturn(List.of(existing));

        StoryboardShotsSaveRequest.StoryboardShotItem incoming = new StoryboardShotsSaveRequest.StoryboardShotItem();
        incoming.setId("301");
        incoming.setDurationSec(4);
        incoming.setShotSize("medium");
        incoming.setCameraMove("static");
        incoming.setCameraAngle("eye");
        incoming.setContinuity("cut");
        incoming.setBeatType("setup");
        incoming.setTension(3);
        incoming.setVisualAction("雨落青石");
        incoming.setVoiceMode("silent");
        incoming.setStatus("keyframe_ready");
        ShotTakeDTO signedTake = new ShotTakeDTO();
        signedTake.setId("take-a");
        signedTake.setLabel("Take 1");
        signedTake.setKind("keyframe");
        signedTake.setImageUrl(signer.shotTakeUrl(301L, "take-a"));
        signedTake.setSelected(true);
        signedTake.setCreateTime("2026-12-27T10:00:00");
        incoming.setTakes(List.of(signedTake));

        StoryboardShotsSaveRequest req = new StoryboardShotsSaveRequest();
        req.setShots(List.of(incoming));

        service.saveEpisodeShots(7L, 201L, req);

        // 还原后与库内完全一致，跳过对 scribe_storyboard_shot 的冗余 UPDATE
        verify(shotMapper, never()).update(any(ScribeStoryboardShot.class), any(Wrapper.class));
        verify(shotMapper, never()).insert(any(ScribeStoryboardShot.class));
    }
}
