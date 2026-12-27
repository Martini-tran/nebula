package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.CastingGroupSaveRequest;
import com.nebula.scribe.dto.CastingGroupUpdateRequest;
import com.nebula.scribe.dto.CastingImagesBatchAddRequest;
import com.nebula.scribe.dto.CharacterVoiceSaveRequest;
import com.nebula.scribe.dto.WorkStyleBibleSaveRequest;
import com.nebula.scribe.entity.ScribeCastingGroup;
import com.nebula.scribe.entity.ScribeCastingImage;
import com.nebula.scribe.entity.ScribeCharacterVoice;
import com.nebula.scribe.entity.ScribeLoreEntry;
import com.nebula.scribe.entity.ScribeStyleBible;
import com.nebula.scribe.entity.ScribeWork;
import com.nebula.scribe.mapper.ScribeCastingGroupMapper;
import com.nebula.scribe.mapper.ScribeCastingImageMapper;
import com.nebula.scribe.mapper.ScribeCharacterVoiceMapper;
import com.nebula.scribe.mapper.ScribeLoreEntryMapper;
import com.nebula.scribe.mapper.ScribeStyleBibleMapper;
import com.nebula.scribe.mapper.ScribeWorkMapper;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.vo.CastingGroupVO;
import com.nebula.scribe.vo.CharacterVoiceVO;
import com.nebula.scribe.vo.WorkStyleBibleVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 视觉定妆服务单元测试
 * 1. 验证图集组创建默认标记、无图禁止锁定、批量加图主图自动补位与排序步长
 * 2. 验证全剧画风圣经兜底与角色音色档案 Upsert 逻辑
 *
 * @date: 2026-12-26 17:28:00
 * @author xiangqian
 */
class ScribeCastingServiceImplTest {

    /**
     * 模拟定妆图集组 Mapper
     */
    private ScribeCastingGroupMapper groupMapper;

    /**
     * 模拟组内参考图 Mapper
     */
    private ScribeCastingImageMapper imageMapper;

    /**
     * 模拟画风圣经 Mapper
     */
    private ScribeStyleBibleMapper styleBibleMapper;

    /**
     * 模拟角色音色 Mapper
     */
    private ScribeCharacterVoiceMapper voiceMapper;

    /**
     * 模拟设定条目 Mapper
     */
    private ScribeLoreEntryMapper loreMapper;

    /**
     * 模拟作品 Mapper
     */
    private ScribeWorkMapper workMapper;

    /**
     * 被测视觉定妆服务
     */
    private ScribeCastingServiceImpl service;

    /**
     * 初始化 MyBatis-Plus 实体元数据
     */
    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ScribeWork.class);
        TableInfoHelper.initTableInfo(assistant, ScribeLoreEntry.class);
        TableInfoHelper.initTableInfo(assistant, ScribeCastingGroup.class);
        TableInfoHelper.initTableInfo(assistant, ScribeCastingImage.class);
        TableInfoHelper.initTableInfo(assistant, ScribeStyleBible.class);
        TableInfoHelper.initTableInfo(assistant, ScribeCharacterVoice.class);
    }

    /**
     * 每个用例前装配作者上下文和基础桩对象
     */
    @BeforeEach
    void setUp() {
        groupMapper = mock(ScribeCastingGroupMapper.class);
        imageMapper = mock(ScribeCastingImageMapper.class);
        styleBibleMapper = mock(ScribeStyleBibleMapper.class);
        voiceMapper = mock(ScribeCharacterVoiceMapper.class);
        loreMapper = mock(ScribeLoreEntryMapper.class);
        workMapper = mock(ScribeWorkMapper.class);
        service = new ScribeCastingServiceImpl(
                groupMapper, imageMapper, styleBibleMapper, voiceMapper, loreMapper, new ScribeWorkGuard(workMapper));

        UserContext.set(42L, "author", Collections.emptyList(), Collections.emptyList());
        ScribeWork work = new ScribeWork();
        work.setId(7L);
        work.setUserId(42L);
        when(workMapper.selectOne(any(Wrapper.class))).thenReturn(work);
        when(loreMapper.selectCount(any(Wrapper.class))).thenReturn(1L);
        doAnswer(inv -> {
            inv.<ScribeCastingGroup>getArgument(0).setId(101L);
            return 1;
        }).when(groupMapper).insert(any(ScribeCastingGroup.class));
    }

    /**
     * 清理作者上下文
     */
    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    /**
     * 验证角色首个图集组自动设为默认出片组且默认状态为草稿
     */
    @Test
    void createFirstGroupAutoBecomesDefault() {
        when(groupMapper.selectCount(any(Wrapper.class))).thenReturn(0L);
        CastingGroupSaveRequest req = new CastingGroupSaveRequest();
        req.setCharacterId(1L);
        req.setName("  常服定妆 · 城南捕快 ");
        req.setStyle("cinematic_ancient");
        req.setAspectRatio("9:16");

        CastingGroupVO vo = service.createGroup(7L, req);

        assertEquals("101", vo.getId());
        assertEquals("常服定妆 · 城南捕快", vo.getName());
        assertTrue(vo.getIsDefault());
        assertEquals("draft", vo.getStatus());
    }

    /**
     * 验证组内无参考图时禁止锁定为已定妆状态
     */
    @Test
    void updateGroupRejectsLockWithoutImages() {
        ScribeCastingGroup grp = new ScribeCastingGroup();
        grp.setId(101L);
        grp.setWorkId(7L);
        grp.setCharacterId(1L);
        when(groupMapper.selectOne(any(Wrapper.class))).thenReturn(grp);
        when(imageMapper.selectCount(any(Wrapper.class))).thenReturn(0L);

        CastingGroupUpdateRequest req = new CastingGroupUpdateRequest();
        req.setStatus("locked");

        BizException ex = assertThrows(BizException.class, () -> service.updateGroup(7L, 101L, req));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getCode());
    }

    /**
     * 验证批量添加多张参考图时自动将首张设为主图并按 1000 间隔排序
     */
    @Test
    void addImagesAssignsPrimaryAndSparseOrder() {
        ScribeCastingGroup grp = new ScribeCastingGroup();
        grp.setId(101L);
        grp.setWorkId(7L);
        grp.setCharacterId(1L);
        grp.setName("常服定妆");
        grp.setStyle("cinematic_ancient");
        grp.setAspectRatio("9:16");
        grp.setStatus("draft");
        when(groupMapper.selectOne(any(Wrapper.class))).thenReturn(grp);
        when(groupMapper.selectById(101L)).thenReturn(grp);
        when(imageMapper.selectSummaryByGroupIds(any(), any())).thenReturn(List.of());

        AtomicLong seq = new AtomicLong(500L);
        doAnswer(inv -> {
            inv.<ScribeCastingImage>getArgument(0).setId(seq.incrementAndGet());
            return 1;
        }).when(imageMapper).insert(any(ScribeCastingImage.class));

        CastingImagesBatchAddRequest.CastingImageAddItem item1 = new CastingImagesBatchAddRequest.CastingImageAddItem();
        item1.setUrl("https://cdn.example.com/1.png");
        item1.setRole("front");
        item1.setLabel("正面特写");

        CastingImagesBatchAddRequest.CastingImageAddItem item2 = new CastingImagesBatchAddRequest.CastingImageAddItem();
        item2.setUrl("https://cdn.example.com/2.png");
        item2.setRole("turnaround");
        item2.setLabel("三视图");

        CastingImagesBatchAddRequest req = new CastingImagesBatchAddRequest();
        req.setItems(List.of(item1, item2));

        service.addImages(7L, 101L, req);

        ArgumentCaptor<ScribeCastingImage> captor = ArgumentCaptor.forClass(ScribeCastingImage.class);
        verify(imageMapper, times(2)).insert(captor.capture());
        List<ScribeCastingImage> saved = captor.getAllValues();
        assertTrue(saved.get(0).getIsPrimary());
        assertEquals(1000, saved.get(0).getSortOrder());
        assertFalse(saved.get(1).getIsPrimary());
        assertEquals(2000, saved.get(1).getSortOrder());
    }

    /**
     * 验证未配置画风圣经时返回默认竖屏古装模板，保存时自动新建
     */
    @Test
    void styleBibleReturnsDefaultAndSavesNewRecord() {
        when(styleBibleMapper.selectOne(any(Wrapper.class))).thenReturn(null);

        WorkStyleBibleVO defaults = service.getStyleBible(7L);
        assertEquals(7L, defaults.getWorkId());
        assertEquals("9:16", defaults.getAspectRatio());

        WorkStyleBibleSaveRequest req = new WorkStyleBibleSaveRequest();
        req.setStyle("cyber_noir");
        req.setAspectRatio("9:16");
        req.setStylePrompt("moody noir rain");

        WorkStyleBibleVO saved = service.saveStyleBible(7L, req);
        verify(styleBibleMapper).insert(any(ScribeStyleBible.class));
        assertEquals("cyber_noir", saved.getStyle());
    }

    /**
     * 验证保存角色音色档案时缺省语速自动回退 4.5 字/秒
     */
    @Test
    void saveVoiceDefaultsSpeakingRateWhenOmitted() {
        when(voiceMapper.selectOne(any(Wrapper.class))).thenReturn(null);
        CharacterVoiceSaveRequest req = new CharacterVoiceSaveRequest();
        req.setVoiceTone("低沉克制青年男声");
        req.setTtsVoiceId("zh_male_shenyan_v1");

        CharacterVoiceVO vo = service.saveVoice(7L, 1L, req);

        verify(voiceMapper).insert(any(ScribeCharacterVoice.class));
        assertEquals(new BigDecimal("4.5"), vo.getSpeakingRate());
        assertEquals("zh_male_shenyan_v1", vo.getTtsVoiceId());
    }
}
