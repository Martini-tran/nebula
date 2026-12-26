package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.LoreRelationSaveRequest;
import com.nebula.scribe.entity.ScribeLoreEntry;
import com.nebula.scribe.entity.ScribeLoreRelation;
import com.nebula.scribe.entity.ScribeWork;
import com.nebula.scribe.enums.RelationCategory;
import com.nebula.scribe.mapper.ScribeLoreEntryMapper;
import com.nebula.scribe.mapper.ScribeLoreRelationMapper;
import com.nebula.scribe.service.ScribeRelationService;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.vo.LoreRelationVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * 人物与设定关系边服务实现
 * 1. 基于作品归属守卫隔离不同作者的数据访问
 * 2. 新建关系边前校验源、目标设定条目均存在于当前作品且互不相同
 * 3. 使用逻辑删除保留可追溯删除时间
 *
 * @date: 2026-12-26 17:19:00
 * @author xiangqian
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScribeRelationServiceImpl implements ScribeRelationService {

    /**
     * 关系边数据访问接口
     */
    private final ScribeLoreRelationMapper relationMapper;

    /**
     * 设定条目数据访问接口，用于校验关系两端节点归属
     */
    private final ScribeLoreEntryMapper loreMapper;

    /**
     * 作品归属校验组件
     */
    private final ScribeWorkGuard workGuard;

    /**
     * 查询作品下所有未删除的关系边（按主键升序）
     *
     * @param workId 作品ID
     * @return 关系边视图列表
     */
    @Override
    public List<LoreRelationVO> list(Long workId) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        List<ScribeLoreRelation> records = relationMapper.selectList(
                new LambdaQueryWrapper<ScribeLoreRelation>()
                        .eq(ScribeLoreRelation::getWorkId, work.getId())
                        .orderByAsc(ScribeLoreRelation::getId));
        return records.stream().map(this::toVO).toList();
    }

    /**
     * 创建作品下的设定关系边，校验端点存在性与类别合法性
     *
     * @param workId 作品ID
     * @param req    关系边保存请求体
     * @return 新建后的关系边视图对象
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public LoreRelationVO create(Long workId, LoreRelationSaveRequest req) {
        validateRequest(req);
        ScribeWork work = workGuard.requireOwnedWork(workId);
        ensureEndpointsOwned(work.getId(), req.getSourceId(), req.getTargetId());

        ScribeLoreRelation entity = new ScribeLoreRelation();
        entity.setWorkId(work.getId());
        entity.setSourceId(req.getSourceId());
        entity.setTargetId(req.getTargetId());
        entity.setLabel(req.getLabel().trim());
        entity.setCategory(req.getCategory());
        entity.setNote(trimToNull(req.getNote()));
        relationMapper.insert(entity);

        log.info("设定关系边已创建, relationId={}, workId={}, sourceId={}, targetId={}, category={}",
                entity.getId(), work.getId(), entity.getSourceId(), entity.getTargetId(), entity.getCategory());
        return toVO(entity);
    }

    /**
     * 逻辑删除指定关系边
     *
     * @param workId     作品ID
     * @param relationId 关系边ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long workId, Long relationId) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        ScribeLoreRelation current = relationId == null ? null : relationMapper.selectOne(
                new LambdaQueryWrapper<ScribeLoreRelation>()
                        .eq(ScribeLoreRelation::getId, relationId)
                        .eq(ScribeLoreRelation::getWorkId, work.getId()));
        if (current == null) {
            log.warn("删除关系边失败：记录不存在或无权访问, workId={}, relationId={}", work.getId(), relationId);
            throw new BizException(HttpStatus.NOT_FOUND, "关系边不存在");
        }

        ScribeLoreRelation patch = new ScribeLoreRelation();
        patch.setId(current.getId());
        patch.setDeleteTime(LocalDateTime.now());
        relationMapper.updateById(patch);
        relationMapper.deleteById(current.getId());

        log.info("设定关系边已删除, relationId={}, workId={}", current.getId(), work.getId());
    }

    /**
     * 校验新建关系边请求的基础参数与业务约束
     *
     * @param req 请求体
     */
    private void validateRequest(LoreRelationSaveRequest req) {
        if (req == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请求参数不能为空");
        }
        if (req.getSourceId() == null || req.getTargetId() == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请选择关系两端的设定节点");
        }
        if (Objects.equals(req.getSourceId(), req.getTargetId())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "源节点与目标节点不能相同");
        }
        if (!RelationCategory.isValid(req.getCategory())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "关系类别取值不合法");
        }
        if (!StringUtils.hasText(req.getLabel())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "关系标签不能为空");
        }
    }

    /**
     * 校验源节点与目标节点均属于当前作品且未被删除
     *
     * @param workId   作品ID
     * @param sourceId 源设定条目ID
     * @param targetId 目标设定条目ID
     */
    private void ensureEndpointsOwned(Long workId, Long sourceId, Long targetId) {
        Long matched = loreMapper.selectCount(new LambdaQueryWrapper<ScribeLoreEntry>()
                .eq(ScribeLoreEntry::getWorkId, workId)
                .in(ScribeLoreEntry::getId, List.of(sourceId, targetId)));
        if (matched == null || matched < 2L) {
            log.warn("新建关系边失败：端点设定不存在或不属于当前作品, workId={}, sourceId={}, targetId={}",
                    workId, sourceId, targetId);
            throw new BizException(HttpStatus.NOT_FOUND, "关联的设定条目不存在");
        }
    }

    /**
     * 去除首尾空白并将空字符串规范为 null
     *
     * @param value 原始字符串
     * @return 规范化后的字符串或 null
     */
    private static String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    /**
     * 将关系边实体转换为响应视图对象
     *
     * @param entity 数据库表实体
     * @return 响应视图对象
     */
    private LoreRelationVO toVO(ScribeLoreRelation entity) {
        LoreRelationVO vo = new LoreRelationVO();
        vo.setId(entity.getId());
        vo.setWorkId(entity.getWorkId());
        vo.setSourceId(entity.getSourceId());
        vo.setTargetId(entity.getTargetId());
        vo.setLabel(entity.getLabel());
        vo.setCategory(entity.getCategory());
        vo.setNote(entity.getNote());
        vo.setUpdateTime(entity.getUpdateTime());
        return vo;
    }
}
