package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.EpisodeDistributionSaveRequest;
import com.nebula.scribe.dto.EpisodePlatformReleaseDTO;
import com.nebula.scribe.dto.WorkDistributionConfigSaveRequest;
import com.nebula.scribe.entity.ScribeDistributionConfig;
import com.nebula.scribe.entity.ScribeEpisodeDistribution;
import com.nebula.scribe.entity.ScribeStoryboardEpisode;
import com.nebula.scribe.entity.ScribeWork;
import com.nebula.scribe.mapper.ScribeDistributionConfigMapper;
import com.nebula.scribe.mapper.ScribeEpisodeDistributionMapper;
import com.nebula.scribe.mapper.ScribeStoryboardEpisodeMapper;
import com.nebula.scribe.mapper.ScribeWorkMapper;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.vo.EpisodeDistributionVO;
import com.nebula.scribe.vo.WorkDistributionConfigVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 剧集生命周期与多平台发行管理服务单元测试
 * 1. 验证作品级发行总配置的默认模板兜底、平台编码校验与 Upsert 持久化
 * 2. 验证单集发行元数据的分镜集归属校验、平台去重规范化与非法枚举拦截
 *
 * @date: 2026-12-26 17:42:00
 * @author xiangqian
 */
class ScribeDistributionServiceImplTest {

    /**
     * 模拟作品发行配置 Mapper
     */
    private ScribeDistributionConfigMapper configMapper;

    /**
     * 模拟单集发行记录 Mapper
     */
    private ScribeEpisodeDistributionMapper episodeDistMapper;

    /**
     * 模拟分镜集 Mapper
     */
    private ScribeStoryboardEpisodeMapper episodeMapper;

    /**
     * 模拟作品 Mapper
     */
    private ScribeWorkMapper workMapper;

    /**
     * 被测发行管理服务
     */
    private ScribeDistributionServiceImpl service;

    /**
     * 初始化 MyBatis-Plus 实体元数据
     */
    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ScribeWork.class);
        TableInfoHelper.initTableInfo(assistant, ScribeStoryboardEpisode.class);
        TableInfoHelper.initTableInfo(assistant, ScribeDistributionConfig.class);
        TableInfoHelper.initTableInfo(assistant, ScribeEpisodeDistribution.class);
    }

    /**
     * 每个用例前装配登录作者与作品桩对象
     */
    @BeforeEach
    void setUp() {
        configMapper = mock(ScribeDistributionConfigMapper.class);
        episodeDistMapper = mock(ScribeEpisodeDistributionMapper.class);
        episodeMapper = mock(ScribeStoryboardEpisodeMapper.class);
        workMapper = mock(ScribeWorkMapper.class);
        service = new ScribeDistributionServiceImpl(
                configMapper, episodeDistMapper, episodeMapper, new ScribeWorkGuard(workMapper));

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
     * 验证未配置发行总设置时返回主流 4 平台默认配置，保存后正确持久化
     */
    @Test
    void configReturnsDefaultAndSavesNewRecord() {
        when(configMapper.selectOne(any(Wrapper.class))).thenReturn(null);

        WorkDistributionConfigVO defaults = service.getConfig(7L);
        assertEquals(7L, defaults.getWorkId());
        assertEquals(4, defaults.getEnabledPlatforms().size());
        assertEquals(10, defaults.getFreeEpisodeLimit());

        WorkDistributionConfigSaveRequest req = new WorkDistributionConfigSaveRequest();
        req.setEnabledPlatforms(List.of("hongguo", "douyin", "hongguo"));
        req.setMonetizationModel("free_ad");
        req.setFreeEpisodeLimit(15);
        req.setDefaultHashtags(List.of("#古装悬疑", "#反转短剧"));
        req.setPlannedTotalEpisodes(80);

        WorkDistributionConfigVO saved = service.saveConfig(7L, req);

        verify(configMapper).insert(any(ScribeDistributionConfig.class));
        assertEquals(List.of("hongguo", "douyin"), saved.getEnabledPlatforms());
        assertEquals("free_ad", saved.getMonetizationModel());
        assertEquals(80, saved.getPlannedTotalEpisodes());
    }

    /**
     * 验证保存作品发行配置包含不支持的平台编码时抛出 400 异常
     */
    @Test
    void saveConfigRejectsUnsupportedPlatform() {
        WorkDistributionConfigSaveRequest req = new WorkDistributionConfigSaveRequest();
        req.setEnabledPlatforms(List.of("hongguo", "unknown_platform"));
        req.setMonetizationModel("freemium_paywall");
        req.setFreeEpisodeLimit(10);
        req.setPlannedTotalEpisodes(60);

        BizException ex = assertThrows(BizException.class, () -> service.saveConfig(7L, req));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getCode());
    }

    /**
     * 验证保存单集发行元数据时校验分镜集归属、去重平台记录并保存播放复盘数据
     */
    @Test
    void saveEpisodeDistributionPersistsReleases() {
        when(episodeMapper.selectCount(any(Wrapper.class))).thenReturn(1L);
        when(episodeDistMapper.selectOne(any(Wrapper.class))).thenReturn(null);

        EpisodePlatformReleaseDTO r1 = new EpisodePlatformReleaseDTO();
        r1.setPlatform("douyin");
        r1.setStatus("published");
        r1.setCustomTitle("第1集：雨夜斩妖！");
        r1.setHashtags(List.of("#国风短剧", "#国风短剧"));
        r1.setViews(125000L);
        r1.setCompletionRate(new BigDecimal("68.4"));

        EpisodeDistributionSaveRequest req = new EpisodeDistributionSaveRequest();
        req.setStage("published");
        req.setAccessType("free");
        req.setPlannedReleaseDate("2026-12-30");
        req.setCoverTitle("开局灭门，他亮出镇妖令");
        req.setReleases(List.of(r1));

        EpisodeDistributionVO saved = service.saveEpisodeDistribution(7L, 201L, req);

        verify(episodeDistMapper).insert(any(ScribeEpisodeDistribution.class));
        assertEquals("201", saved.getEpisodeId());
        assertEquals("published", saved.getStage());
        assertEquals(1, saved.getReleases().size());
        assertEquals(List.of("#国风短剧"), saved.getReleases().getFirst().getHashtags());
        assertEquals(125000L, saved.getReleases().getFirst().getViews());
    }

    /**
     * 验证保存单集发行元数据时若分镜集不存在则拒绝写入孤儿记录
     */
    @Test
    void saveEpisodeDistributionRejectsMissingEpisode() {
        when(episodeMapper.selectCount(any(Wrapper.class))).thenReturn(0L);

        EpisodeDistributionSaveRequest req = new EpisodeDistributionSaveRequest();
        req.setStage("planning");
        req.setAccessType("free");
        req.setReleases(List.of());

        BizException ex = assertThrows(BizException.class, () -> service.saveEpisodeDistribution(7L, 999L, req));
        assertEquals(HttpStatus.NOT_FOUND, ex.getCode());
    }
}
