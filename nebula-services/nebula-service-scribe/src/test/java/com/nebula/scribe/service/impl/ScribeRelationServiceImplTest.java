package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.LoreRelationSaveRequest;
import com.nebula.scribe.entity.ScribeLoreEntry;
import com.nebula.scribe.entity.ScribeLoreRelation;
import com.nebula.scribe.entity.ScribeWork;
import com.nebula.scribe.mapper.ScribeLoreEntryMapper;
import com.nebula.scribe.mapper.ScribeLoreRelationMapper;
import com.nebula.scribe.mapper.ScribeWorkMapper;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.vo.LoreRelationVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 人物与设定关系边服务单元测试
 * 1. 验证关系边创建、参数合法性、端点同作品归属校验与逻辑删除流程
 *
 * @date: 2026-12-26 17:21:00
 * @author xiangqian
 */
class ScribeRelationServiceImplTest {

    /**
     * 模拟关系边 Mapper
     */
    private ScribeLoreRelationMapper relationMapper;

    /**
     * 模拟设定条目 Mapper
     */
    private ScribeLoreEntryMapper loreMapper;

    /**
     * 模拟作品 Mapper
     */
    private ScribeWorkMapper workMapper;

    /**
     * 被测关系边服务实例
     */
    private ScribeRelationServiceImpl service;

    /**
     * 初始化 MyBatis-Plus 实体元数据，支持 LambdaWrapper 解析
     */
    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ScribeWork.class);
        TableInfoHelper.initTableInfo(assistant, ScribeLoreEntry.class);
        TableInfoHelper.initTableInfo(assistant, ScribeLoreRelation.class);
    }

    /**
     * 每个用例前初始化默认作者上下文与所属作品桩数据
     */
    @BeforeEach
    void setUp() {
        relationMapper = mock(ScribeLoreRelationMapper.class);
        loreMapper = mock(ScribeLoreEntryMapper.class);
        workMapper = mock(ScribeWorkMapper.class);
        service = new ScribeRelationServiceImpl(relationMapper, loreMapper, new ScribeWorkGuard(workMapper));

        UserContext.set(42L, "author", Collections.emptyList(), Collections.emptyList());
        ScribeWork work = new ScribeWork();
        work.setId(7L);
        work.setUserId(42L);
        when(workMapper.selectOne(any(Wrapper.class))).thenReturn(work);
        when(loreMapper.selectCount(any(Wrapper.class))).thenReturn(2L);
        doAnswer(inv -> {
            inv.<ScribeLoreRelation>getArgument(0).setId(200L);
            return 1;
        }).when(relationMapper).insert(any(ScribeLoreRelation.class));
    }

    /**
     * 用例结束后清理线程上下文
     */
    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    /**
     * 验证合法关系边创建会裁剪空白并返回正确视图
     */
    @Test
    void createTrimsFieldsAndPersists() {
        LoreRelationSaveRequest req = new LoreRelationSaveRequest();
        req.setSourceId(1L);
        req.setTargetId(2L);
        req.setLabel("  旧识  ");
        req.setCategory("ally");
        req.setNote("   ");

        LoreRelationVO vo = service.create(7L, req);

        ArgumentCaptor<ScribeLoreRelation> captor = ArgumentCaptor.forClass(ScribeLoreRelation.class);
        verify(relationMapper).insert(captor.capture());
        ScribeLoreRelation saved = captor.getValue();
        assertEquals(7L, saved.getWorkId());
        assertEquals(1L, saved.getSourceId());
        assertEquals(2L, saved.getTargetId());
        assertEquals("旧识", saved.getLabel());
        assertEquals("ally", saved.getCategory());
        assertNull(saved.getNote());

        assertEquals(200L, vo.getId());
        assertEquals("旧识", vo.getLabel());
    }

    /**
     * 验证源节点与目标节点相同时返回 400
     */
    @Test
    void createRejectsSelfLoop() {
        LoreRelationSaveRequest req = new LoreRelationSaveRequest();
        req.setSourceId(1L);
        req.setTargetId(1L);
        req.setLabel("自指");
        req.setCategory("other");

        BizException ex = assertThrows(BizException.class, () -> service.create(7L, req));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getCode());
        verify(relationMapper, never()).insert(any(ScribeLoreRelation.class));
    }

    /**
     * 验证非法关系类别返回 400
     */
    @Test
    void createRejectsInvalidCategory() {
        LoreRelationSaveRequest req = new LoreRelationSaveRequest();
        req.setSourceId(1L);
        req.setTargetId(2L);
        req.setLabel("未知");
        req.setCategory("invalid_type");

        BizException ex = assertThrows(BizException.class, () -> service.create(7L, req));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getCode());
        verify(relationMapper, never()).insert(any(ScribeLoreRelation.class));
    }

    /**
     * 验证端点设定不存在或跨作品时返回 404
     */
    @Test
    void createRejectsMissingEndpoint() {
        when(loreMapper.selectCount(any(Wrapper.class))).thenReturn(1L);
        LoreRelationSaveRequest req = new LoreRelationSaveRequest();
        req.setSourceId(1L);
        req.setTargetId(999L);
        req.setLabel("敌对");
        req.setCategory("rival");

        BizException ex = assertThrows(BizException.class, () -> service.create(7L, req));
        assertEquals(HttpStatus.NOT_FOUND, ex.getCode());
        verify(relationMapper, never()).insert(any(ScribeLoreRelation.class));
    }

    /**
     * 验证删除先记录删除时间再执行逻辑删除
     */
    @Test
    void deleteRecordsDeleteTimeThenLogicallyDeletes() {
        ScribeLoreRelation existing = new ScribeLoreRelation();
        existing.setId(55L);
        existing.setWorkId(7L);
        when(relationMapper.selectOne(any(Wrapper.class))).thenReturn(existing);

        service.delete(7L, 55L);

        InOrder order = inOrder(relationMapper);
        ArgumentCaptor<ScribeLoreRelation> patchCaptor = ArgumentCaptor.forClass(ScribeLoreRelation.class);
        order.verify(relationMapper).updateById(patchCaptor.capture());
        order.verify(relationMapper).deleteById(55L);
        assertNotNull(patchCaptor.getValue().getDeleteTime());
    }

    /**
     * 验证查询关系边返回映射后的视图列表
     */
    @Test
    void listMapsEntitiesToVOs() {
        ScribeLoreRelation rel = new ScribeLoreRelation();
        rel.setId(10L);
        rel.setWorkId(7L);
        rel.setSourceId(1L);
        rel.setTargetId(2L);
        rel.setLabel("暗中调查");
        rel.setCategory("secret");
        when(relationMapper.selectList(any(Wrapper.class))).thenReturn(List.of(rel));

        List<LoreRelationVO> result = service.list(7L);
        assertEquals(1, result.size());
        assertEquals("暗中调查", result.getFirst().getLabel());
        assertEquals("secret", result.getFirst().getCategory());
    }
}
