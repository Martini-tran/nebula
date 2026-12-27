package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.CastingGroupSaveRequest;
import com.nebula.scribe.dto.CastingGroupUpdateRequest;
import com.nebula.scribe.dto.CastingImageReorderRequest;
import com.nebula.scribe.dto.CastingImageUpdateRequest;
import com.nebula.scribe.dto.CastingImagesBatchAddRequest;
import com.nebula.scribe.dto.CharacterVoiceSaveRequest;
import com.nebula.scribe.dto.WorkStyleBibleSaveRequest;
import com.nebula.scribe.entity.ScribeCastingGroup;
import com.nebula.scribe.entity.ScribeCastingImage;
import com.nebula.scribe.entity.ScribeCharacterVoice;
import com.nebula.scribe.entity.ScribeLoreEntry;
import com.nebula.scribe.entity.ScribeStyleBible;
import com.nebula.scribe.entity.ScribeWork;
import com.nebula.scribe.enums.CastingGroupStatus;
import com.nebula.scribe.enums.CastingShotRole;
import com.nebula.scribe.mapper.ScribeCastingGroupMapper;
import com.nebula.scribe.mapper.ScribeCastingImageMapper;
import com.nebula.scribe.mapper.ScribeCharacterVoiceMapper;
import com.nebula.scribe.mapper.ScribeLoreEntryMapper;
import com.nebula.scribe.mapper.ScribeStyleBibleMapper;
import com.nebula.scribe.media.ScribeMediaSigner;
import com.nebula.scribe.service.ScribeCastingService;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.util.JsonLists;
import com.nebula.scribe.vo.CastingGroupVO;
import com.nebula.scribe.vo.CastingImageVO;
import com.nebula.scribe.vo.CharacterVoiceVO;
import com.nebula.scribe.vo.WorkStyleBibleVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 视觉定妆服务实现
 * 1. 维护人物、场景与道具的一组多张定妆参考图，并保证默认出片组与主参考图唯一性
 * 2. 维护作品级全剧画风圣经与角色音色档案，均严格通过作品归属守卫隔离作者数据
 *
 * @date: 2026-12-26 17:26:00
 * @author xiangqian
 */
@Slf4j
@Service
public class ScribeCastingServiceImpl implements ScribeCastingService {

    /**
     * 组内图片稀疏排序步长
     */
    private static final int SORT_STEP = 1000;

    /**
     * 默认角色语速（单位：字/秒）
     */
    private static final BigDecimal DEFAULT_SPEAKING_RATE = new BigDecimal("4.5");

    /**
     * 定妆图集组数据访问接口
     */
    private final ScribeCastingGroupMapper groupMapper;

    /**
     * 定妆参考图数据访问接口
     */
    private final ScribeCastingImageMapper imageMapper;

    /**
     * 全剧画风圣经数据访问接口
     */
    private final ScribeStyleBibleMapper styleBibleMapper;

    /**
     * 角色音色档案数据访问接口
     */
    private final ScribeCharacterVoiceMapper voiceMapper;

    /**
     * 设定条目数据访问接口，用于校验资产条目同作品归属
     */
    private final ScribeLoreEntryMapper loreMapper;

    /**
     * 作品归属守卫
     */
    private final ScribeWorkGuard workGuard;

    /**
     * 二进制定妆图直链签名器
     */
    private final ScribeMediaSigner mediaSigner;

    /**
     * 构造视觉定妆服务（Spring 自动装配入口）
     *
     * @param groupMapper      定妆图集组 Mapper
     * @param imageMapper      定妆参考图 Mapper
     * @param styleBibleMapper 画风圣经 Mapper
     * @param voiceMapper      角色音色 Mapper
     * @param loreMapper       设定条目 Mapper
     * @param workGuard        作品归属守卫
     * @param mediaSigner      定妆图直链签名器
     */
    @Autowired
    public ScribeCastingServiceImpl(ScribeCastingGroupMapper groupMapper,
                                    ScribeCastingImageMapper imageMapper,
                                    ScribeStyleBibleMapper styleBibleMapper,
                                    ScribeCharacterVoiceMapper voiceMapper,
                                    ScribeLoreEntryMapper loreMapper,
                                    ScribeWorkGuard workGuard,
                                    ScribeMediaSigner mediaSigner) {
        this.groupMapper = groupMapper;
        this.imageMapper = imageMapper;
        this.styleBibleMapper = styleBibleMapper;
        this.voiceMapper = voiceMapper;
        this.loreMapper = loreMapper;
        this.workGuard = workGuard;
        this.mediaSigner = mediaSigner;
    }

    /**
     * 构造视觉定妆服务（兼容单测的默认签名器重载）
     *
     * @param groupMapper      定妆图集组 Mapper
     * @param imageMapper      定妆参考图 Mapper
     * @param styleBibleMapper 画风圣经 Mapper
     * @param voiceMapper      角色音色 Mapper
     * @param loreMapper       设定条目 Mapper
     * @param workGuard        作品归属守卫
     */
    public ScribeCastingServiceImpl(ScribeCastingGroupMapper groupMapper,
                                    ScribeCastingImageMapper imageMapper,
                                    ScribeStyleBibleMapper styleBibleMapper,
                                    ScribeCharacterVoiceMapper voiceMapper,
                                    ScribeLoreEntryMapper loreMapper,
                                    ScribeWorkGuard workGuard) {
        this(groupMapper, imageMapper, styleBibleMapper, voiceMapper, loreMapper, workGuard, new ScribeMediaSigner());
    }

    /**
     * 批量查询作品下的视觉定妆图集组及其有序参考图，避免 N+1 查询
     *
     * @param workId      作品ID
     * @param characterId 可选设定条目ID
     * @return 图集组视图列表
     */
    @Override
    public List<CastingGroupVO> listGroups(Long workId, Long characterId) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        List<ScribeCastingGroup> groups = groupMapper.selectList(
                new LambdaQueryWrapper<ScribeCastingGroup>()
                        .eq(ScribeCastingGroup::getWorkId, work.getId())
                        .eq(characterId != null, ScribeCastingGroup::getCharacterId, characterId)
                        .orderByDesc(ScribeCastingGroup::getIsDefault)
                        .orderByDesc(ScribeCastingGroup::getUpdateTime)
                        .orderByDesc(ScribeCastingGroup::getId));
        if (groups.isEmpty()) {
            return List.of();
        }

        List<Long> groupIds = groups.stream().map(ScribeCastingGroup::getId).toList();
        List<ScribeCastingImage> allImages = imageMapper.selectSummaryByGroupIds(work.getId(), groupIds);
        if (allImages == null) {
            allImages = Collections.emptyList();
        }
        Map<Long, List<ScribeCastingImage>> imagesByGroup = allImages.stream()
                .collect(Collectors.groupingBy(ScribeCastingImage::getGroupId));

        return groups.stream()
                .map(g -> toGroupVO(g, imagesByGroup.getOrDefault(g.getId(), Collections.emptyList())))
                .toList();
    }

    /**
     * 新建视觉定妆图集组，首组自动设为默认出片组
     *
     * @param workId 作品ID
     * @param req    创建请求体
     * @return 创建后的图集组视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CastingGroupVO createGroup(Long workId, CastingGroupSaveRequest req) {
        if (req == null || req.getCharacterId() == null || !StringUtils.hasText(req.getName())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "关联设定条目与图集组名称不能为空");
        }
        String status = StringUtils.hasText(req.getStatus()) ? req.getStatus() : CastingGroupStatus.DRAFT.getCode();
        if (!CastingGroupStatus.isValid(status)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "定妆组状态取值不合法");
        }

        ScribeWork work = workGuard.requireOwnedWork(workId);
        ensureLoreOwned(work.getId(), req.getCharacterId());

        Long siblingCount = groupMapper.selectCount(new LambdaQueryWrapper<ScribeCastingGroup>()
                .eq(ScribeCastingGroup::getWorkId, work.getId())
                .eq(ScribeCastingGroup::getCharacterId, req.getCharacterId()));
        boolean makeDefault = Boolean.TRUE.equals(req.getIsDefault()) || siblingCount == null || siblingCount == 0L;
        if (makeDefault && siblingCount != null && siblingCount > 0L) {
            clearDefaultForAsset(work.getId(), req.getCharacterId(), null);
        }

        ScribeCastingGroup entity = new ScribeCastingGroup();
        entity.setWorkId(work.getId());
        entity.setCharacterId(req.getCharacterId());
        entity.setName(req.getName().trim());
        entity.setDescription(trimToNull(req.getDescription()));
        entity.setEpisodeScope(trimToNull(req.getEpisodeScope()));
        entity.setStyle(req.getStyle().trim());
        entity.setAspectRatio(req.getAspectRatio().trim());
        entity.setVisualPrompt(trimToNull(req.getVisualPrompt()));
        entity.setNegativePrompt(trimToNull(req.getNegativePrompt()));
        entity.setIsDefault(makeDefault);
        entity.setStatus(status);
        groupMapper.insert(entity);

        log.info("视觉定妆图集组已创建, groupId={}, workId={}, characterId={}, isDefault={}",
                entity.getId(), work.getId(), entity.getCharacterId(), makeDefault);
        return toGroupVO(entity, List.of());
    }

    /**
     * 局部更新定妆图集组，锁定定妆前校验组内至少存在一张参考图
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @param req     更新请求体
     * @return 更新后的图集组视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CastingGroupVO updateGroup(Long workId, Long groupId, CastingGroupUpdateRequest req) {
        if (req == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请求参数不能为空");
        }
        ScribeCastingGroup current = requireOwnedGroup(workId, groupId);

        if (req.getStatus() != null) {
            if (!CastingGroupStatus.isValid(req.getStatus())) {
                throw new BizException(HttpStatus.BAD_REQUEST, "定妆组状态取值不合法");
            }
            if (CastingGroupStatus.LOCKED.getCode().equals(req.getStatus())) {
                Long imgCount = imageMapper.selectCount(new LambdaQueryWrapper<ScribeCastingImage>()
                        .eq(ScribeCastingImage::getWorkId, current.getWorkId())
                        .eq(ScribeCastingImage::getGroupId, current.getId()));
                if (imgCount == null || imgCount <= 0L) {
                    throw new BizException(HttpStatus.BAD_REQUEST, "请先上传至少一张参考图后再锁定定妆");
                }
            }
        }

        if (Boolean.TRUE.equals(req.getIsDefault())) {
            clearDefaultForAsset(current.getWorkId(), current.getCharacterId(), current.getId());
        }

        LambdaUpdateWrapper<ScribeCastingGroup> wrapper = new LambdaUpdateWrapper<ScribeCastingGroup>()
                .eq(ScribeCastingGroup::getId, current.getId())
                .eq(ScribeCastingGroup::getWorkId, current.getWorkId());

        if (req.getName() != null) {
            if (!StringUtils.hasText(req.getName())) {
                throw new BizException(HttpStatus.BAD_REQUEST, "图集组名称不能为空");
            }
            wrapper.set(ScribeCastingGroup::getName, req.getName().trim());
        }
        if (req.getDescription() != null) {
            wrapper.set(ScribeCastingGroup::getDescription, trimToNull(req.getDescription()));
        }
        if (req.getEpisodeScope() != null) {
            wrapper.set(ScribeCastingGroup::getEpisodeScope, trimToNull(req.getEpisodeScope()));
        }
        if (req.getStyle() != null && StringUtils.hasText(req.getStyle())) {
            wrapper.set(ScribeCastingGroup::getStyle, req.getStyle().trim());
        }
        if (req.getAspectRatio() != null && StringUtils.hasText(req.getAspectRatio())) {
            wrapper.set(ScribeCastingGroup::getAspectRatio, req.getAspectRatio().trim());
        }
        if (req.getVisualPrompt() != null) {
            wrapper.set(ScribeCastingGroup::getVisualPrompt, trimToNull(req.getVisualPrompt()));
        }
        if (req.getNegativePrompt() != null) {
            wrapper.set(ScribeCastingGroup::getNegativePrompt, trimToNull(req.getNegativePrompt()));
        }
        if (req.getIsDefault() != null) {
            wrapper.set(ScribeCastingGroup::getIsDefault, req.getIsDefault());
        }
        if (req.getStatus() != null) {
            wrapper.set(ScribeCastingGroup::getStatus, req.getStatus());
        }

        groupMapper.update(new ScribeCastingGroup(), wrapper);
        log.info("视觉定妆图集组已更新, groupId={}, workId={}, status={}, isDefault={}",
                current.getId(), current.getWorkId(), req.getStatus(), req.getIsDefault());
        return loadGroupVO(current.getWorkId(), current.getId());
    }

    /**
     * 逻辑删除图集组及其下全部参考图；若为默认组则自动递补同资产下一个图集组为默认
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteGroup(Long workId, Long groupId) {
        ScribeCastingGroup current = requireOwnedGroup(workId, groupId);
        LocalDateTime now = LocalDateTime.now();

        // 先逻辑删除组内图片
        imageMapper.update(new ScribeCastingImage(), new LambdaUpdateWrapper<ScribeCastingImage>()
                .eq(ScribeCastingImage::getWorkId, current.getWorkId())
                .eq(ScribeCastingImage::getGroupId, current.getId())
                .set(ScribeCastingImage::getDeleteTime, now));
        imageMapper.delete(new LambdaQueryWrapper<ScribeCastingImage>()
                .eq(ScribeCastingImage::getWorkId, current.getWorkId())
                .eq(ScribeCastingImage::getGroupId, current.getId()));

        ScribeCastingGroup patch = new ScribeCastingGroup();
        patch.setId(current.getId());
        patch.setDeleteTime(now);
        groupMapper.updateById(patch);
        groupMapper.deleteById(current.getId());

        if (Boolean.TRUE.equals(current.getIsDefault())) {
            List<ScribeCastingGroup> remaining = groupMapper.selectList(
                    new LambdaQueryWrapper<ScribeCastingGroup>()
                            .eq(ScribeCastingGroup::getWorkId, current.getWorkId())
                            .eq(ScribeCastingGroup::getCharacterId, current.getCharacterId())
                            .orderByDesc(ScribeCastingGroup::getUpdateTime)
                            .orderByDesc(ScribeCastingGroup::getId));
            if (!remaining.isEmpty()) {
                ScribeCastingGroup nextDefault = new ScribeCastingGroup();
                nextDefault.setId(remaining.getFirst().getId());
                nextDefault.setIsDefault(true);
                groupMapper.updateById(nextDefault);
            }
        }

        log.info("视觉定妆图集组已删除, groupId={}, workId={}, characterId={}",
                current.getId(), current.getWorkId(), current.getCharacterId());
    }

    /**
     * 向定妆图集组批量添加多张参考图
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @param req     批量图片请求体
     * @return 更新后的图集组视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CastingGroupVO addImages(Long workId, Long groupId, CastingImagesBatchAddRequest req) {
        if (req == null || req.getItems() == null || req.getItems().isEmpty()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "待添加图片列表不能为空");
        }
        for (CastingImagesBatchAddRequest.CastingImageAddItem item : req.getItems()) {
            if (!StringUtils.hasText(item.getUrl())) {
                throw new BizException(HttpStatus.BAD_REQUEST, "图片地址不能为空");
            }
            if (!CastingShotRole.isValid(item.getRole())) {
                throw new BizException(HttpStatus.BAD_REQUEST, "参考图视角取值不合法");
            }
        }

        ScribeCastingGroup group = requireOwnedGroup(workId, groupId);
        List<ScribeCastingImage> existing = queryGroupImages(group.getWorkId(), group.getId());
        int maxOrder = existing.stream()
                .map(ScribeCastingImage::getSortOrder)
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .max()
                .orElse(0);
        boolean hasPrimary = existing.stream().anyMatch(img -> Boolean.TRUE.equals(img.getIsPrimary()));

        boolean explicitPrimaryRequested = req.getItems().stream()
                .anyMatch(item -> Boolean.TRUE.equals(item.getIsPrimary()));
        if (explicitPrimaryRequested && hasPrimary) {
            clearPrimaryInGroup(group.getWorkId(), group.getId(), null);
            hasPrimary = false;
        }

        int inserted = 0;
        for (int i = 0; i < req.getItems().size(); i++) {
            CastingImagesBatchAddRequest.CastingImageAddItem item = req.getItems().get(i);
            maxOrder += SORT_STEP;
            boolean makePrimary = Boolean.TRUE.equals(item.getIsPrimary()) || (!hasPrimary && i == 0);
            if (makePrimary) {
                hasPrimary = true;
            }

            ScribeCastingImage img = new ScribeCastingImage();
            img.setWorkId(group.getWorkId());
            img.setGroupId(group.getId());
            img.setUrl(item.getUrl().trim());
            img.setRole(item.getRole());
            img.setLabel(trimToNull(item.getLabel()));
            img.setNote(trimToNull(item.getNote()));
            img.setIsPrimary(makePrimary);
            img.setSortOrder(maxOrder);
            img.setFileName(trimToNull(item.getFileName()));
            img.setWidth(item.getWidth());
            img.setHeight(item.getHeight());
            imageMapper.insert(img);
            inserted++;
        }

        touchGroupUpdateTime(group.getId());
        log.info("定妆组批量添加参考图完成, groupId={}, workId={}, addedCount={}",
                group.getId(), group.getWorkId(), inserted);
        return loadGroupVO(group.getWorkId(), group.getId());
    }

    /**
     * 更新组内单张参考图元信息，支持主参考图切换
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @param imageId 参考图ID
     * @param req     更新请求体
     * @return 更新后的图集组视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CastingGroupVO updateImage(Long workId, Long groupId, Long imageId, CastingImageUpdateRequest req) {
        if (req == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请求参数不能为空");
        }
        if (req.getRole() != null && !CastingShotRole.isValid(req.getRole())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "参考图视角取值不合法");
        }
        ScribeCastingGroup group = requireOwnedGroup(workId, groupId);
        ScribeCastingImage current = requireGroupImage(group.getWorkId(), group.getId(), imageId);

        if (Boolean.TRUE.equals(req.getIsPrimary())) {
            clearPrimaryInGroup(group.getWorkId(), group.getId(), current.getId());
        }

        LambdaUpdateWrapper<ScribeCastingImage> wrapper = new LambdaUpdateWrapper<ScribeCastingImage>()
                .eq(ScribeCastingImage::getId, current.getId())
                .eq(ScribeCastingImage::getGroupId, group.getId());
        if (req.getRole() != null) {
            wrapper.set(ScribeCastingImage::getRole, req.getRole());
        }
        if (req.getLabel() != null) {
            wrapper.set(ScribeCastingImage::getLabel, trimToNull(req.getLabel()));
        }
        if (req.getNote() != null) {
            wrapper.set(ScribeCastingImage::getNote, trimToNull(req.getNote()));
        }
        if (req.getIsPrimary() != null) {
            wrapper.set(ScribeCastingImage::getIsPrimary, req.getIsPrimary());
        }

        imageMapper.update(new ScribeCastingImage(), wrapper);
        touchGroupUpdateTime(group.getId());
        log.info("定妆参考图已更新, imageId={}, groupId={}, workId={}",
                current.getId(), group.getId(), group.getWorkId());
        return loadGroupVO(group.getWorkId(), group.getId());
    }

    /**
     * 移除组内单张参考图，若为主图则自动递补剩余第一张为主图
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @param imageId 参考图ID
     * @return 更新后的图集组视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CastingGroupVO deleteImage(Long workId, Long groupId, Long imageId) {
        ScribeCastingGroup group = requireOwnedGroup(workId, groupId);
        ScribeCastingImage current = requireGroupImage(group.getWorkId(), group.getId(), imageId);

        ScribeCastingImage patch = new ScribeCastingImage();
        patch.setId(current.getId());
        patch.setDeleteTime(LocalDateTime.now());
        imageMapper.updateById(patch);
        imageMapper.deleteById(current.getId());

        if (Boolean.TRUE.equals(current.getIsPrimary())) {
            List<ScribeCastingImage> remaining = queryGroupImages(group.getWorkId(), group.getId());
            if (!remaining.isEmpty()) {
                ScribeCastingImage promote = new ScribeCastingImage();
                promote.setId(remaining.getFirst().getId());
                promote.setIsPrimary(true);
                imageMapper.updateById(promote);
            }
        }

        touchGroupUpdateTime(group.getId());
        log.info("定妆参考图已移除, imageId={}, groupId={}, workId={}",
                current.getId(), group.getId(), group.getWorkId());
        return loadGroupVO(group.getWorkId(), group.getId());
    }

    /**
     * 按目标顺序重排定妆组内参考图
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @param req     重排请求体
     * @return 重排后的图集组视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CastingGroupVO reorderImages(Long workId, Long groupId, CastingImageReorderRequest req) {
        if (req == null || req.getImageIds() == null || req.getImageIds().isEmpty()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "图片ID列表不能为空");
        }
        ScribeCastingGroup group = requireOwnedGroup(workId, groupId);
        List<ScribeCastingImage> existing = queryGroupImages(group.getWorkId(), group.getId());
        if (existing.isEmpty()) {
            return toGroupVO(group, List.of());
        }

        Map<Long, ScribeCastingImage> remaining = new LinkedHashMap<>();
        for (ScribeCastingImage img : existing) {
            remaining.put(img.getId(), img);
        }

        List<ScribeCastingImage> ordered = new ArrayList<>(existing.size());
        for (Long id : JsonLists.cleanLongs(req.getImageIds())) {
            ScribeCastingImage matched = remaining.remove(id);
            if (matched != null) {
                ordered.add(matched);
            }
        }
        ordered.addAll(remaining.values());

        int updated = 0;
        for (int i = 0; i < ordered.size(); i++) {
            ScribeCastingImage img = ordered.get(i);
            int targetOrder = (i + 1) * SORT_STEP;
            if (!Objects.equals(img.getSortOrder(), targetOrder)) {
                img.setSortOrder(targetOrder);
                ScribeCastingImage patch = new ScribeCastingImage();
                patch.setId(img.getId());
                patch.setSortOrder(targetOrder);
                imageMapper.updateById(patch);
                updated++;
            }
        }

        touchGroupUpdateTime(group.getId());
        log.info("定妆组参考图已重排, groupId={}, workId={}, total={}, updated={}",
                group.getId(), group.getWorkId(), ordered.size(), updated);
        return toGroupVO(group, ordered);
    }

    /**
     * 查询作品的全剧画风圣经，未保存过时返回默认画风模板
     *
     * @param workId 作品ID
     * @return 全剧画风圣经视图
     */
    @Override
    public WorkStyleBibleVO getStyleBible(Long workId) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        ScribeStyleBible bible = styleBibleMapper.selectOne(new LambdaQueryWrapper<ScribeStyleBible>()
                .eq(ScribeStyleBible::getWorkId, work.getId()));
        if (bible == null) {
            WorkStyleBibleVO defaults = new WorkStyleBibleVO();
            defaults.setWorkId(work.getId());
            defaults.setStyle("cinematic_ancient");
            defaults.setAspectRatio("9:16");
            return defaults;
        }
        return toStyleBibleVO(bible);
    }

    /**
     * 保存作品的全剧画风圣经（存在则覆盖更新，不存在则新建）
     *
     * @param workId 作品ID
     * @param req    保存请求体
     * @return 保存后的画风圣经视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public WorkStyleBibleVO saveStyleBible(Long workId, WorkStyleBibleSaveRequest req) {
        if (req == null || !StringUtils.hasText(req.getStyle()) || !StringUtils.hasText(req.getAspectRatio())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "画风与目标画幅不能为空");
        }
        ScribeWork work = workGuard.requireOwnedWork(workId);
        ScribeStyleBible existing = styleBibleMapper.selectOne(new LambdaQueryWrapper<ScribeStyleBible>()
                .eq(ScribeStyleBible::getWorkId, work.getId()));

        if (existing == null) {
            ScribeStyleBible created = new ScribeStyleBible();
            created.setWorkId(work.getId());
            created.setStyle(req.getStyle().trim());
            created.setAspectRatio(req.getAspectRatio().trim());
            created.setPaletteNote(trimToNull(req.getPaletteNote()));
            created.setCameraLanguage(trimToNull(req.getCameraLanguage()));
            created.setStylePrompt(trimToNull(req.getStylePrompt()));
            created.setNegativePrompt(trimToNull(req.getNegativePrompt()));
            styleBibleMapper.insert(created);
            log.info("全剧画风圣经已创建, workId={}, style={}, aspectRatio={}",
                    work.getId(), created.getStyle(), created.getAspectRatio());
            return toStyleBibleVO(created);
        }

        styleBibleMapper.update(new ScribeStyleBible(), new LambdaUpdateWrapper<ScribeStyleBible>()
                .eq(ScribeStyleBible::getId, existing.getId())
                .set(ScribeStyleBible::getStyle, req.getStyle().trim())
                .set(ScribeStyleBible::getAspectRatio, req.getAspectRatio().trim())
                .set(ScribeStyleBible::getPaletteNote, trimToNull(req.getPaletteNote()))
                .set(ScribeStyleBible::getCameraLanguage, trimToNull(req.getCameraLanguage()))
                .set(ScribeStyleBible::getStylePrompt, trimToNull(req.getStylePrompt()))
                .set(ScribeStyleBible::getNegativePrompt, trimToNull(req.getNegativePrompt())));
        log.info("全剧画风圣经已更新, workId={}, style={}, aspectRatio={}",
                work.getId(), req.getStyle(), req.getAspectRatio());
        ScribeStyleBible refreshed = styleBibleMapper.selectById(existing.getId());
        return toStyleBibleVO(refreshed != null ? refreshed : existing);
    }

    /**
     * 获取作品下的全部角色音色档案
     *
     * @param workId 作品ID
     * @return 音色档案列表
     */
    @Override
    public List<CharacterVoiceVO> listVoices(Long workId) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        List<ScribeCharacterVoice> list = voiceMapper.selectList(
                new LambdaQueryWrapper<ScribeCharacterVoice>()
                        .eq(ScribeCharacterVoice::getWorkId, work.getId())
                        .orderByAsc(ScribeCharacterVoice::getId));
        return list.stream().map(this::toVoiceVO).toList();
    }

    /**
     * 保存角色音色档案（不存在则新建，存在则覆盖更新）
     *
     * @param workId      作品ID
     * @param characterId 角色设定条目ID
     * @param req         音色保存请求体
     * @return 保存后的音色档案视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CharacterVoiceVO saveVoice(Long workId, Long characterId, CharacterVoiceSaveRequest req) {
        if (req == null || !StringUtils.hasText(req.getVoiceTone())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "声线人设定位不能为空");
        }
        ScribeWork work = workGuard.requireOwnedWork(workId);
        ensureLoreOwned(work.getId(), characterId);

        BigDecimal rate = req.getSpeakingRate() != null ? req.getSpeakingRate() : DEFAULT_SPEAKING_RATE;
        ScribeCharacterVoice existing = voiceMapper.selectOne(new LambdaQueryWrapper<ScribeCharacterVoice>()
                .eq(ScribeCharacterVoice::getWorkId, work.getId())
                .eq(ScribeCharacterVoice::getCharacterId, characterId));

        if (existing == null) {
            ScribeCharacterVoice created = new ScribeCharacterVoice();
            created.setWorkId(work.getId());
            created.setCharacterId(characterId);
            created.setVoiceTone(req.getVoiceTone().trim());
            created.setSpeakingRate(rate);
            created.setEmotionStyle(trimToNull(req.getEmotionStyle()));
            created.setTtsVoiceId(trimToNull(req.getTtsVoiceId()));
            created.setSampleNote(trimToNull(req.getSampleNote()));
            voiceMapper.insert(created);
            log.info("角色音色档案已创建, workId={}, characterId={}, speakingRate={}",
                    work.getId(), characterId, rate);
            return toVoiceVO(created);
        }

        voiceMapper.update(new ScribeCharacterVoice(), new LambdaUpdateWrapper<ScribeCharacterVoice>()
                .eq(ScribeCharacterVoice::getId, existing.getId())
                .set(ScribeCharacterVoice::getVoiceTone, req.getVoiceTone().trim())
                .set(ScribeCharacterVoice::getSpeakingRate, rate)
                .set(ScribeCharacterVoice::getEmotionStyle, trimToNull(req.getEmotionStyle()))
                .set(ScribeCharacterVoice::getTtsVoiceId, trimToNull(req.getTtsVoiceId()))
                .set(ScribeCharacterVoice::getSampleNote, trimToNull(req.getSampleNote())));
        log.info("角色音色档案已更新, workId={}, characterId={}, speakingRate={}",
                work.getId(), characterId, rate);
        ScribeCharacterVoice refreshed = voiceMapper.selectById(existing.getId());
        return toVoiceVO(refreshed != null ? refreshed : existing);
    }

    /**
     * 校验设定条目属于当前作品且有效
     *
     * @param workId  作品ID
     * @param entryId 设定条目ID
     */
    private void ensureLoreOwned(Long workId, Long entryId) {
        Long count = entryId == null ? 0L : loreMapper.selectCount(new LambdaQueryWrapper<ScribeLoreEntry>()
                .eq(ScribeLoreEntry::getId, entryId)
                .eq(ScribeLoreEntry::getWorkId, workId));
        if (count == null || count <= 0L) {
            log.warn("定妆关联设定条目不存在或跨作品, workId={}, entryId={}", workId, entryId);
            throw new BizException(HttpStatus.NOT_FOUND, "关联设定条目不存在");
        }
    }

    /**
     * 校验定妆图集组属于当前作者的作品
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @return 图集组实体
     */
    private ScribeCastingGroup requireOwnedGroup(Long workId, Long groupId) {
        ScribeWork work = workGuard.requireOwnedWork(workId);
        ScribeCastingGroup group = groupId == null ? null : groupMapper.selectOne(
                new LambdaQueryWrapper<ScribeCastingGroup>()
                        .eq(ScribeCastingGroup::getId, groupId)
                        .eq(ScribeCastingGroup::getWorkId, work.getId()));
        if (group == null) {
            log.warn("定妆图集组不存在或无权访问, workId={}, groupId={}", work.getId(), groupId);
            throw new BizException(HttpStatus.NOT_FOUND, "定妆图集组不存在");
        }
        return group;
    }

    /**
     * 校验参考图属于指定定妆图集组
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @param imageId 参考图ID
     * @return 参考图实体
     */
    private ScribeCastingImage requireGroupImage(Long workId, Long groupId, Long imageId) {
        ScribeCastingImage img = imageId == null ? null : imageMapper.selectOne(
                new LambdaQueryWrapper<ScribeCastingImage>()
                        .eq(ScribeCastingImage::getId, imageId)
                        .eq(ScribeCastingImage::getGroupId, groupId)
                        .eq(ScribeCastingImage::getWorkId, workId));
        if (img == null) {
            log.warn("定妆参考图不存在, workId={}, groupId={}, imageId={}", workId, groupId, imageId);
            throw new BizException(HttpStatus.NOT_FOUND, "参考图不存在");
        }
        return img;
    }

    /**
     * 取消同一资产下其他图集组的默认标记
     *
     * @param workId         作品ID
     * @param characterId    设定条目ID
     * @param excludeGroupId 需排除的图集组ID（可为空）
     */
    private void clearDefaultForAsset(Long workId, Long characterId, Long excludeGroupId) {
        groupMapper.update(new ScribeCastingGroup(), new LambdaUpdateWrapper<ScribeCastingGroup>()
                .eq(ScribeCastingGroup::getWorkId, workId)
                .eq(ScribeCastingGroup::getCharacterId, characterId)
                .ne(excludeGroupId != null, ScribeCastingGroup::getId, excludeGroupId)
                .set(ScribeCastingGroup::getIsDefault, false));
    }

    /**
     * 取消同一图集组内其他图片的主参考图标记
     *
     * @param workId         作品ID
     * @param groupId        图集组ID
     * @param excludeImageId 需排除的图片ID（可为空）
     */
    private void clearPrimaryInGroup(Long workId, Long groupId, Long excludeImageId) {
        imageMapper.update(new ScribeCastingImage(), new LambdaUpdateWrapper<ScribeCastingImage>()
                .eq(ScribeCastingImage::getWorkId, workId)
                .eq(ScribeCastingImage::getGroupId, groupId)
                .ne(excludeImageId != null, ScribeCastingImage::getId, excludeImageId)
                .set(ScribeCastingImage::getIsPrimary, false));
    }

    /**
     * 查询组内有序参考图实体列表
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @return 有序参考图实体列表
     */
    private List<ScribeCastingImage> queryGroupImages(Long workId, Long groupId) {
        List<ScribeCastingImage> list = imageMapper.selectSummaryByGroupIds(workId, List.of(groupId));
        return list != null ? list : Collections.emptyList();
    }

    /**
     * 刷新图集组更新时间
     *
     * @param groupId 图集组ID
     */
    private void touchGroupUpdateTime(Long groupId) {
        groupMapper.update(new ScribeCastingGroup(), new LambdaUpdateWrapper<ScribeCastingGroup>()
                .eq(ScribeCastingGroup::getId, groupId)
                .set(ScribeCastingGroup::getUpdateTime, LocalDateTime.now()));
    }

    /**
     * 重新加载完整的图集组视图（含最新图片列表）
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @return 完整图集组视图
     */
    private CastingGroupVO loadGroupVO(Long workId, Long groupId) {
        ScribeCastingGroup group = groupMapper.selectById(groupId);
        if (group == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "定妆图集组不存在");
        }
        return toGroupVO(group, queryGroupImages(workId, groupId));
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

    /**
     * 将图集组及图片实体转换为响应视图
     *
     * @param group  图集组实体
     * @param images 组内有序图片实体
     * @return 图集组视图
     */
    private CastingGroupVO toGroupVO(ScribeCastingGroup group, List<ScribeCastingImage> images) {
        CastingGroupVO vo = new CastingGroupVO();
        vo.setId(group.getId() != null ? String.valueOf(group.getId()) : null);
        vo.setWorkId(group.getWorkId());
        vo.setCharacterId(group.getCharacterId());
        vo.setName(group.getName());
        vo.setDescription(group.getDescription());
        vo.setEpisodeScope(group.getEpisodeScope());
        vo.setStyle(group.getStyle());
        vo.setAspectRatio(group.getAspectRatio());
        vo.setVisualPrompt(group.getVisualPrompt());
        vo.setNegativePrompt(group.getNegativePrompt());
        vo.setIsDefault(Boolean.TRUE.equals(group.getIsDefault()));
        vo.setStatus(group.getStatus());
        vo.setImages(images.stream().map(this::toImageVO).toList());
        vo.setUpdateTime(group.getUpdateTime());
        return vo;
    }

    /**
     * 将单张参考图实体转换为响应视图
     *
     * @param img 参考图实体
     * @return 参考图视图
     */
    private CastingImageVO toImageVO(ScribeCastingImage img) {
        CastingImageVO vo = new CastingImageVO();
        vo.setId(img.getId() != null ? String.valueOf(img.getId()) : null);
        // DataURI 存库行改为返回带 HMAC 签名的轻量可缓存二进制直链，避免列表 JSON 传输数 MB Base64
        String rawUrl = img.getUrl();
        if (img.getId() != null && (!StringUtils.hasText(rawUrl) || rawUrl.startsWith("data:"))) {
            vo.setUrl(mediaSigner.castingImageUrl(img.getId()));
        } else {
            vo.setUrl(rawUrl);
        }
        vo.setRole(img.getRole());
        vo.setLabel(img.getLabel());
        vo.setNote(img.getNote());
        vo.setIsPrimary(Boolean.TRUE.equals(img.getIsPrimary()));
        vo.setSortOrder(img.getSortOrder());
        vo.setFileName(img.getFileName());
        vo.setWidth(img.getWidth());
        vo.setHeight(img.getHeight());
        vo.setCreateTime(img.getCreateTime());
        return vo;
    }

    /**
     * 将画风圣经实体转换为响应视图
     *
     * @param entity 画风圣经实体
     * @return 视图对象
     */
    private WorkStyleBibleVO toStyleBibleVO(ScribeStyleBible entity) {
        WorkStyleBibleVO vo = new WorkStyleBibleVO();
        vo.setWorkId(entity.getWorkId());
        vo.setStyle(entity.getStyle());
        vo.setAspectRatio(entity.getAspectRatio());
        vo.setPaletteNote(entity.getPaletteNote());
        vo.setCameraLanguage(entity.getCameraLanguage());
        vo.setStylePrompt(entity.getStylePrompt());
        vo.setNegativePrompt(entity.getNegativePrompt());
        vo.setUpdateTime(entity.getUpdateTime());
        return vo;
    }

    /**
     * 将角色音色实体转换为响应视图
     *
     * @param entity 音色实体
     * @return 视图对象
     */
    private CharacterVoiceVO toVoiceVO(ScribeCharacterVoice entity) {
        CharacterVoiceVO vo = new CharacterVoiceVO();
        vo.setWorkId(entity.getWorkId());
        vo.setCharacterId(entity.getCharacterId());
        vo.setVoiceTone(entity.getVoiceTone());
        vo.setSpeakingRate(entity.getSpeakingRate());
        vo.setEmotionStyle(entity.getEmotionStyle());
        vo.setTtsVoiceId(entity.getTtsVoiceId());
        vo.setSampleNote(entity.getSampleNote());
        vo.setUpdateTime(entity.getUpdateTime());
        return vo;
    }
}
