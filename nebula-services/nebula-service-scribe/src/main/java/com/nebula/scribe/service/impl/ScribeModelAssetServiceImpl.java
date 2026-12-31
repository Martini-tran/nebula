package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.common.oss.api.ObjectStorageService;
import com.nebula.scribe.dto.ModelAssetSaveRequest;
import com.nebula.scribe.dto.ModelAssetUsageCreateRequest;
import com.nebula.scribe.dto.ModelCategorySaveRequest;
import com.nebula.scribe.dto.ModelFacetSaveRequest;
import com.nebula.scribe.entity.ScribeModelAsset;
import com.nebula.scribe.entity.ScribeModelCategory;
import com.nebula.scribe.entity.ScribeModelFacet;
import com.nebula.scribe.entity.ScribeModelFile;
import com.nebula.scribe.entity.ScribeModelUsage;
import com.nebula.scribe.mapper.ScribeModelAssetMapper;
import com.nebula.scribe.mapper.ScribeModelCategoryMapper;
import com.nebula.scribe.mapper.ScribeModelFacetMapper;
import com.nebula.scribe.mapper.ScribeModelFileMapper;
import com.nebula.scribe.mapper.ScribeModelUsageMapper;
import com.nebula.scribe.media.ScribeMediaStorageService;
import com.nebula.scribe.service.ScribeModelAssetService;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.vo.ModelAssetVO;
import com.nebula.scribe.vo.ModelSchemaVO;
import com.nebula.scribe.vo.ScribeMediaUploadVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 全局 3D 模型资产库服务实现（PostgreSQL 原生 JSONB 独立建模）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScribeModelAssetServiceImpl implements ScribeModelAssetService {

    private static final long MAX_MODEL_FILE_BYTES = 200L * 1024 * 1024;

    private static final Set<String> SUPPORTED_FORMATS = Set.of(
            "glb", "fbx", "blend", "obj", "mtl", "stl", "zip", "other");

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
    };

    private static final TypeReference<Map<String, String>> STRING_MAP = new TypeReference<>() {
    };

    private static final TypeReference<List<ModelSchemaVO.OptionItem>> OPTION_LIST = new TypeReference<>() {
    };

    private final ScribeModelCategoryMapper categoryMapper;
    private final ScribeModelFacetMapper facetMapper;
    private final ScribeModelAssetMapper assetMapper;
    private final ScribeModelFileMapper fileMapper;
    private final ScribeModelUsageMapper usageMapper;
    private final ScribeMediaStorageService mediaStorageService;
    private final ObjectProvider<ObjectStorageService> objectStorageProvider;

    @Value("${nebula.scribe.media.public-bucket:public}")
    private String publicBucket;

    @Autowired(required = false)
    private ScribeWorkGuard workGuard;

    // =========================================================================
    // 动态分类与筛选维度 Schema 管理
    // =========================================================================

    @Override
    public ModelSchemaVO getSchema(boolean includeDisabled) {
        List<ScribeModelCategory> categories = categoryMapper.selectList(
                new LambdaQueryWrapper<ScribeModelCategory>()
                        .eq(!includeDisabled, ScribeModelCategory::getEnabled, 1)
                        .orderByAsc(ScribeModelCategory::getSortOrder, ScribeModelCategory::getId));

        List<ScribeModelFacet> facets = facetMapper.selectList(
                new LambdaQueryWrapper<ScribeModelFacet>()
                        .eq(!includeDisabled, ScribeModelFacet::getEnabled, 1)
                        .orderByAsc(ScribeModelFacet::getSortOrder, ScribeModelFacet::getId));

        ModelSchemaVO vo = new ModelSchemaVO();
        vo.setCategories(categories.stream().map(this::toCategoryVO).toList());
        vo.setFacets(facets.stream().map(this::toFacetVO).toList());
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ModelSchemaVO saveCategory(ModelCategorySaveRequest req) {
        requireUserId();
        String code = req.getCode().trim();
        String label = req.getLabel().trim();
        String icon = StringUtils.hasText(req.getIcon()) ? req.getIcon().trim() : "lucide:box";
        int sortOrder = req.getSortOrder() != null ? req.getSortOrder() : 100;
        int enabled = req.getEnabled() == null || req.getEnabled() ? 1 : 0;

        ScribeModelCategory existingByCode = categoryMapper.selectOne(
                new LambdaQueryWrapper<ScribeModelCategory>()
                        .eq(ScribeModelCategory::getCode, code)
                        .last("LIMIT 1"));

        if (req.getId() != null) {
            ScribeModelCategory target = categoryMapper.selectById(req.getId());
            if (target == null) {
                throw new BizException(HttpStatus.NOT_FOUND, "分类不存在");
            }
            if (existingByCode != null && !existingByCode.getId().equals(target.getId())) {
                throw new BizException(HttpStatus.BAD_REQUEST, "分类编码已存在：" + code);
            }
            target.setCode(code);
            target.setLabel(label);
            target.setIcon(icon);
            target.setSortOrder(sortOrder);
            target.setEnabled(enabled);
            categoryMapper.updateById(target);
        } else {
            if (existingByCode != null) {
                throw new BizException(HttpStatus.BAD_REQUEST, "分类编码已存在：" + code);
            }
            ScribeModelCategory entity = new ScribeModelCategory();
            entity.setCode(code);
            entity.setLabel(label);
            entity.setIcon(icon);
            entity.setSortOrder(sortOrder);
            entity.setEnabled(enabled);
            categoryMapper.insert(entity);
        }
        return getSchema(true);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ModelSchemaVO deleteCategory(Long id) {
        requireUserId();
        ScribeModelCategory target = categoryMapper.selectById(id);
        if (target == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "分类不存在");
        }
        Long refCount = assetMapper.selectCount(
                new LambdaQueryWrapper<ScribeModelAsset>()
                        .eq(ScribeModelAsset::getCategoryCode, target.getCode()));
        if (refCount != null && refCount > 0) {
            throw new BizException(HttpStatus.BAD_REQUEST,
                    "该分类下仍有 " + refCount + " 个模型资产，请先迁移或改为停用");
        }
        categoryMapper.deleteById(id);
        return getSchema(true);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ModelSchemaVO saveFacet(ModelFacetSaveRequest req) {
        requireUserId();
        String key = req.getKey().trim();
        String label = req.getLabel().trim();
        List<String> categoryCodes = req.getCategories() == null
                ? Collections.emptyList()
                : req.getCategories().stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .toList();

        List<ModelSchemaVO.OptionItem> cleanOptions = new ArrayList<>();
        if (req.getOptions() != null) {
            for (ModelFacetSaveRequest.OptionItem opt : req.getOptions()) {
                if (opt == null || !StringUtils.hasText(opt.getValue()) || !StringUtils.hasText(opt.getLabel())) {
                    continue;
                }
                ModelSchemaVO.OptionItem item = new ModelSchemaVO.OptionItem();
                item.setValue(opt.getValue().trim());
                item.setLabel(opt.getLabel().trim());
                cleanOptions.add(item);
            }
        }
        int sortOrder = req.getSortOrder() != null ? req.getSortOrder() : 100;
        int enabled = req.getEnabled() == null || req.getEnabled() ? 1 : 0;

        ScribeModelFacet existingByKey = facetMapper.selectOne(
                new LambdaQueryWrapper<ScribeModelFacet>()
                        .eq(ScribeModelFacet::getFacetKey, key)
                        .last("LIMIT 1"));

        String categoriesJson = writeJson(categoryCodes, "[]");
        String optionsJson = writeJson(cleanOptions, "[]");

        if (req.getId() != null) {
            ScribeModelFacet target = facetMapper.selectById(req.getId());
            if (target == null) {
                throw new BizException(HttpStatus.NOT_FOUND, "筛选维度不存在");
            }
            if (existingByKey != null && !existingByKey.getId().equals(target.getId())) {
                throw new BizException(HttpStatus.BAD_REQUEST, "维度编码已存在：" + key);
            }
            target.setFacetKey(key);
            target.setLabel(label);
            target.setCategoryCodes(categoriesJson);
            target.setOptions(optionsJson);
            target.setSortOrder(sortOrder);
            target.setEnabled(enabled);
            facetMapper.updateById(target);
        } else {
            if (existingByKey != null) {
                throw new BizException(HttpStatus.BAD_REQUEST, "维度编码已存在：" + key);
            }
            ScribeModelFacet entity = new ScribeModelFacet();
            entity.setFacetKey(key);
            entity.setLabel(label);
            entity.setCategoryCodes(categoriesJson);
            entity.setOptions(optionsJson);
            entity.setSortOrder(sortOrder);
            entity.setEnabled(enabled);
            facetMapper.insert(entity);
        }
        return getSchema(true);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ModelSchemaVO deleteFacet(Long id) {
        requireUserId();
        ScribeModelFacet target = facetMapper.selectById(id);
        if (target == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "筛选维度不存在");
        }
        facetMapper.deleteById(id);
        return getSchema(true);
    }

    // =========================================================================
    // 3D 模型资产 CRUD 与 PostgreSQL JSONB 多条件筛选
    // =========================================================================

    @Override
    public List<ModelAssetVO> listAssets(String category,
                                         Map<String, List<String>> facets,
                                         List<String> formats,
                                         String keyword,
                                         Long workId,
                                         Boolean onlyPreviewable) {
        Long userId = requireUserId();
        boolean admin = workGuard != null && workGuard.isAdmin(userId);

        LambdaQueryWrapper<ScribeModelAsset> wrapper = new LambdaQueryWrapper<ScribeModelAsset>()
                .eq(!admin, ScribeModelAsset::getUserId, userId);

        if (StringUtils.hasText(category) && !"all".equalsIgnoreCase(category.trim())) {
            wrapper.eq(ScribeModelAsset::getCategoryCode, category.trim());
        }
        if (Boolean.TRUE.equals(onlyPreviewable)) {
            wrapper.isNotNull(ScribeModelAsset::getPreviewGlbUrl)
                    .ne(ScribeModelAsset::getPreviewGlbUrl, "");
        }

        // PostgreSQL 原生 JSONB 多条件组合筛选（同维度 OR，跨维度 AND）
        if (facets != null && !facets.isEmpty()) {
            for (Map.Entry<String, List<String>> entry : facets.entrySet()) {
                String facetKey = entry.getKey();
                List<String> vals = entry.getValue() == null ? Collections.emptyList() : entry.getValue().stream()
                        .filter(StringUtils::hasText)
                        .map(String::trim)
                        .distinct()
                        .toList();
                if (!StringUtils.hasText(facetKey) || vals.isEmpty()) {
                    continue;
                }
                StringBuilder placeholders = new StringBuilder();
                Object[] params = new Object[vals.size() + 1];
                params[0] = facetKey.trim();
                for (int i = 0; i < vals.size(); i++) {
                    if (i > 0) {
                        placeholders.append(", ");
                    }
                    placeholders.append("{").append(i + 1).append("}");
                    params[i + 1] = vals.get(i);
                }
                wrapper.apply("facets ->> {0} IN (" + placeholders + ")", params);
            }
        }

        // 文件格式筛选（多选 OR）
        if (formats != null && !formats.isEmpty()) {
            List<String> cleanFormats = formats.stream()
                    .filter(StringUtils::hasText)
                    .map(s -> s.trim().toLowerCase(Locale.ROOT))
                    .distinct()
                    .toList();
            if (!cleanFormats.isEmpty()) {
                StringBuilder placeholders = new StringBuilder();
                Object[] params = cleanFormats.toArray();
                for (int i = 0; i < cleanFormats.size(); i++) {
                    if (i > 0) {
                        placeholders.append(", ");
                    }
                    placeholders.append("{").append(i).append("}");
                }
                wrapper.apply(
                        "EXISTS (SELECT 1 FROM scribe_model_file f WHERE f.asset_id = scribe_model_asset.id AND f.deleted = 0 AND f.format IN ("
                                + placeholders + "))",
                        params);
            }
        }

        // 关联作品筛选
        if (workId != null) {
            wrapper.apply(
                    "EXISTS (SELECT 1 FROM scribe_model_usage u WHERE u.asset_id = scribe_model_asset.id AND u.deleted = 0 AND u.work_id = {0})",
                    workId);
        }

        // 关键词搜索（名称、备注、标签 JSON、文件名）
        if (StringUtils.hasText(keyword)) {
            String like = "%" + keyword.trim() + "%";
            wrapper.apply(
                    "(name ILIKE {0} OR description ILIKE {0} OR tags::text ILIKE {0} OR EXISTS (SELECT 1 FROM scribe_model_file f WHERE f.asset_id = scribe_model_asset.id AND f.deleted = 0 AND f.file_name ILIKE {0}))",
                    like);
        }

        wrapper.orderByDesc(ScribeModelAsset::getUpdateTime, ScribeModelAsset::getId);
        List<ScribeModelAsset> rows = assetMapper.selectList(wrapper);
        if (rows.isEmpty()) {
            return Collections.emptyList();
        }
        return assembleAssetVOs(rows);
    }

    @Override
    public ModelAssetVO getDetail(Long id) {
        ScribeModelAsset asset = requireOwnedAsset(id);
        return assembleAssetVOs(List.of(asset)).getFirst();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ModelAssetVO createAsset(ModelAssetSaveRequest req) {
        Long userId = requireUserId();
        ScribeModelAsset entity = new ScribeModelAsset();
        entity.setUserId(userId);
        entity.setName(req.getName().trim());
        entity.setCategoryCode(req.getCategory().trim());
        entity.setFacets(writeJson(cleanFacetMap(req.getFacets()), "{}"));
        entity.setTags(writeJson(cleanTags(req.getTags()), "[]"));
        entity.setDescription(req.getDescription() != null ? req.getDescription().trim() : "");
        entity.setSource(StringUtils.hasText(req.getSource()) ? req.getSource().trim() : null);
        entity.setCoverUrl(StringUtils.hasText(req.getCoverUrl()) ? req.getCoverUrl().trim() : null);
        assetMapper.insert(entity);
        return getDetail(entity.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ModelAssetVO updateAsset(Long id, ModelAssetSaveRequest req) {
        ScribeModelAsset target = requireOwnedAsset(id);
        if (StringUtils.hasText(req.getName())) {
            target.setName(req.getName().trim());
        }
        if (StringUtils.hasText(req.getCategory())) {
            target.setCategoryCode(req.getCategory().trim());
        }
        if (req.getFacets() != null) {
            target.setFacets(writeJson(cleanFacetMap(req.getFacets()), "{}"));
        }
        if (req.getTags() != null) {
            target.setTags(writeJson(cleanTags(req.getTags()), "[]"));
        }
        if (req.getDescription() != null) {
            target.setDescription(req.getDescription().trim());
        }
        if (req.getSource() != null) {
            target.setSource(StringUtils.hasText(req.getSource()) ? req.getSource().trim() : null);
        }
        if (req.getCoverUrl() != null) {
            target.setCoverUrl(StringUtils.hasText(req.getCoverUrl()) ? req.getCoverUrl().trim() : null);
        }
        assetMapper.updateById(target);
        return getDetail(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteAsset(Long id) {
        requireOwnedAsset(id);
        fileMapper.delete(new LambdaQueryWrapper<ScribeModelFile>().eq(ScribeModelFile::getAssetId, id));
        usageMapper.delete(new LambdaQueryWrapper<ScribeModelUsage>().eq(ScribeModelUsage::getAssetId, id));
        assetMapper.update(null, new LambdaUpdateWrapper<ScribeModelAsset>()
                .eq(ScribeModelAsset::getId, id)
                .set(ScribeModelAsset::getDeleteTime, LocalDateTime.now()));
        assetMapper.deleteById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ModelAssetVO uploadCover(Long assetId, MultipartFile coverFile) {
        ScribeModelAsset asset = requireOwnedAsset(assetId);
        Long userId = requireUserId();
        ScribeMediaUploadVO uploaded = mediaStorageService.uploadMultipart(coverFile, userId, null, "cover");
        asset.setCoverUrl(uploaded.getUrl());
        assetMapper.updateById(asset);
        return getDetail(assetId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ModelAssetVO uploadFiles(Long assetId, List<MultipartFile> files, List<String> remarks) {
        ScribeModelAsset asset = requireOwnedAsset(assetId);
        Long userId = requireUserId();
        if (files == null || files.isEmpty()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请至少选择一个模型文件");
        }
        ObjectStorageService oss = objectStorageProvider.getIfAvailable();
        if (oss == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "对象存储（MinIO/OSS）未启用，无法上传 3D 模型文件");
        }
        String bucket = StringUtils.hasText(publicBucket) ? publicBucket.trim() : "public";

        for (int i = 0; i < files.size(); i++) {
            MultipartFile mf = files.get(i);
            if (mf == null || mf.isEmpty()) {
                continue;
            }
            if (mf.getSize() > MAX_MODEL_FILE_BYTES) {
                throw new BizException(HttpStatus.BAD_REQUEST, "单个模型文件不能超过 200MB：" + mf.getOriginalFilename());
            }
            String originalName = StringUtils.hasText(mf.getOriginalFilename())
                    ? mf.getOriginalFilename().trim()
                    : "model.bin";
            String format = detectFormat(originalName);
            String ext = extractExtension(originalName);
            String objectKey = String.format("scribe/models/%d/%d/%s%s",
                    userId, assetId, UUID.randomUUID().toString().replace("-", ""), ext);
            String contentType = resolveContentType(format, mf.getContentType());

            String fileUrl;
            try (InputStream in = mf.getInputStream()) {
                fileUrl = oss.upload(bucket, in, objectKey, contentType, mf.getSize());
            } catch (IOException e) {
                log.error("上传 3D 模型文件失败: assetId={}, fileName={}", assetId, originalName, e);
                throw new BizException("上传模型文件失败：" + originalName);
            }

            String remark = (remarks != null && i < remarks.size() && StringUtils.hasText(remarks.get(i)))
                    ? remarks.get(i).trim()
                    : null;

            ScribeModelFile fileEntity = new ScribeModelFile();
            fileEntity.setAssetId(assetId);
            fileEntity.setFormat(format);
            fileEntity.setFileName(originalName);
            fileEntity.setFileUrl(fileUrl);
            fileEntity.setFileSize(mf.getSize());
            fileEntity.setIsPreview(0);
            fileEntity.setRemark(remark);
            fileMapper.insert(fileEntity);
        }

        syncPreviewUrl(asset);
        return getDetail(assetId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ModelAssetVO setPreviewFile(Long assetId, Long fileId) {
        ScribeModelAsset asset = requireOwnedAsset(assetId);
        ScribeModelFile target = fileMapper.selectById(fileId);
        if (target == null || !Objects.equals(target.getAssetId(), assetId)) {
            throw new BizException(HttpStatus.NOT_FOUND, "模型文件不存在");
        }
        if (!"glb".equalsIgnoreCase(target.getFormat())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "仅支持将 .glb 文件设为网页 3D 预览源");
        }

        fileMapper.update(null, new LambdaUpdateWrapper<ScribeModelFile>()
                .eq(ScribeModelFile::getAssetId, assetId)
                .set(ScribeModelFile::getIsPreview, 0));
        target.setIsPreview(1);
        fileMapper.updateById(target);

        asset.setPreviewGlbUrl(target.getFileUrl());
        assetMapper.updateById(asset);
        return getDetail(assetId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ModelAssetVO deleteFile(Long assetId, Long fileId) {
        ScribeModelAsset asset = requireOwnedAsset(assetId);
        ScribeModelFile target = fileMapper.selectById(fileId);
        if (target == null || !Objects.equals(target.getAssetId(), assetId)) {
            throw new BizException(HttpStatus.NOT_FOUND, "模型文件不存在");
        }
        fileMapper.deleteById(fileId);
        syncPreviewUrl(asset);
        return getDetail(assetId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ModelAssetVO addUsage(Long assetId, ModelAssetUsageCreateRequest req) {
        requireOwnedAsset(assetId);
        ScribeModelUsage usage = new ScribeModelUsage();
        usage.setAssetId(assetId);
        usage.setWorkId(req.getWorkId());
        usage.setWorkTitle(req.getWorkTitle().trim());
        usage.setUsageType(StringUtils.hasText(req.getUsageType()) ? req.getUsageType().trim() : "manual");
        usage.setTargetName(StringUtils.hasText(req.getTargetName()) ? req.getTargetName().trim() : null);
        usage.setSnapshotUrl(StringUtils.hasText(req.getSnapshotUrl()) ? req.getSnapshotUrl().trim() : null);
        usage.setRemark(StringUtils.hasText(req.getRemark()) ? req.getRemark().trim() : null);
        usageMapper.insert(usage);
        return getDetail(assetId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ModelAssetVO deleteUsage(Long assetId, Long usageId) {
        requireOwnedAsset(assetId);
        ScribeModelUsage target = usageMapper.selectById(usageId);
        if (target == null || !Objects.equals(target.getAssetId(), assetId)) {
            throw new BizException(HttpStatus.NOT_FOUND, "引用记录不存在");
        }
        usageMapper.deleteById(usageId);
        return getDetail(assetId);
    }

    // =========================================================================
    // 内部辅助方法
    // =========================================================================

    private void syncPreviewUrl(ScribeModelAsset asset) {
        List<ScribeModelFile> files = fileMapper.selectList(
                new LambdaQueryWrapper<ScribeModelFile>()
                        .eq(ScribeModelFile::getAssetId, asset.getId())
                        .orderByAsc(ScribeModelFile::getCreateTime, ScribeModelFile::getId));

        List<ScribeModelFile> glbFiles = files.stream()
                .filter(f -> "glb".equalsIgnoreCase(f.getFormat()))
                .toList();

        if (glbFiles.isEmpty()) {
            asset.setPreviewGlbUrl(null);
            assetMapper.updateById(asset);
            return;
        }

        ScribeModelFile active = glbFiles.stream()
                .filter(f -> Integer.valueOf(1).equals(f.getIsPreview()))
                .findFirst()
                .orElse(glbFiles.getFirst());

        for (ScribeModelFile f : files) {
            int expected = Objects.equals(f.getId(), active.getId()) ? 1 : 0;
            if (!Integer.valueOf(expected).equals(f.getIsPreview())) {
                f.setIsPreview(expected);
                fileMapper.updateById(f);
            }
        }
        asset.setPreviewGlbUrl(active.getFileUrl());
        assetMapper.updateById(asset);
    }

    private List<ModelAssetVO> assembleAssetVOs(List<ScribeModelAsset> assets) {
        List<Long> ids = assets.stream().map(ScribeModelAsset::getId).toList();
        Map<Long, List<ScribeModelFile>> filesByAsset = fileMapper.selectList(
                        new LambdaQueryWrapper<ScribeModelFile>()
                                .in(ScribeModelFile::getAssetId, ids)
                                .orderByAsc(ScribeModelFile::getCreateTime, ScribeModelFile::getId))
                .stream()
                .collect(Collectors.groupingBy(ScribeModelFile::getAssetId));

        Map<Long, List<ScribeModelUsage>> usagesByAsset = usageMapper.selectList(
                        new LambdaQueryWrapper<ScribeModelUsage>()
                                .in(ScribeModelUsage::getAssetId, ids)
                                .orderByDesc(ScribeModelUsage::getCreateTime, ScribeModelUsage::getId))
                .stream()
                .collect(Collectors.groupingBy(ScribeModelUsage::getAssetId));

        return assets.stream().map(a -> {
            ModelAssetVO vo = new ModelAssetVO();
            vo.setId(String.valueOf(a.getId()));
            vo.setName(a.getName());
            vo.setCategory(a.getCategoryCode());
            vo.setFacets(readStringMap(a.getFacets()));
            vo.setTags(readStringList(a.getTags()));
            vo.setDescription(a.getDescription() != null ? a.getDescription() : "");
            vo.setSource(a.getSource());
            vo.setCoverUrl(a.getCoverUrl());
            vo.setPreviewGlbUrl(a.getPreviewGlbUrl());
            vo.setCreatedAt(a.getCreateTime());
            vo.setUpdatedAt(a.getUpdateTime());
            vo.setFiles(filesByAsset.getOrDefault(a.getId(), Collections.emptyList()).stream()
                    .map(this::toFileVO)
                    .toList());
            vo.setUsages(usagesByAsset.getOrDefault(a.getId(), Collections.emptyList()).stream()
                    .map(this::toUsageVO)
                    .toList());
            return vo;
        }).toList();
    }

    private ModelSchemaVO.CategoryItem toCategoryVO(ScribeModelCategory c) {
        ModelSchemaVO.CategoryItem item = new ModelSchemaVO.CategoryItem();
        item.setId(c.getId());
        item.setValue(c.getCode());
        item.setLabel(c.getLabel());
        item.setIcon(c.getIcon());
        item.setSortOrder(c.getSortOrder());
        item.setEnabled(Integer.valueOf(1).equals(c.getEnabled()));
        return item;
    }

    private ModelSchemaVO.FacetItem toFacetVO(ScribeModelFacet f) {
        ModelSchemaVO.FacetItem item = new ModelSchemaVO.FacetItem();
        item.setId(f.getId());
        item.setKey(f.getFacetKey());
        item.setLabel(f.getLabel());
        item.setCategories(readStringList(f.getCategoryCodes()));
        item.setOptions(readOptionList(f.getOptions()));
        item.setSortOrder(f.getSortOrder());
        item.setEnabled(Integer.valueOf(1).equals(f.getEnabled()));
        return item;
    }

    private ModelAssetVO.FileItem toFileVO(ScribeModelFile f) {
        ModelAssetVO.FileItem vo = new ModelAssetVO.FileItem();
        vo.setId(String.valueOf(f.getId()));
        vo.setFormat(f.getFormat());
        vo.setFileName(f.getFileName());
        vo.setFileUrl(f.getFileUrl());
        vo.setFileSize(f.getFileSize());
        vo.setIsPreview(Integer.valueOf(1).equals(f.getIsPreview()));
        vo.setRemark(f.getRemark());
        vo.setCreatedAt(f.getCreateTime());
        return vo;
    }

    private ModelAssetVO.UsageItem toUsageVO(ScribeModelUsage u) {
        ModelAssetVO.UsageItem vo = new ModelAssetVO.UsageItem();
        vo.setId(String.valueOf(u.getId()));
        vo.setWorkId(String.valueOf(u.getWorkId()));
        vo.setWorkTitle(u.getWorkTitle());
        vo.setUsageType(u.getUsageType());
        vo.setTargetName(u.getTargetName());
        vo.setSnapshotUrl(u.getSnapshotUrl());
        vo.setRemark(u.getRemark());
        vo.setCreatedAt(u.getCreateTime());
        return vo;
    }

    private ScribeModelAsset requireOwnedAsset(Long id) {
        Long userId = requireUserId();
        ScribeModelAsset asset = assetMapper.selectById(id);
        if (asset == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "3D 模型资产不存在");
        }
        boolean admin = workGuard != null && workGuard.isAdmin(userId);
        if (!admin && !Objects.equals(asset.getUserId(), userId)) {
            throw new BizException(HttpStatus.FORBIDDEN, "无权操作该 3D 模型资产");
        }
        return asset;
    }

    private Long requireUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BizException(HttpStatus.UNAUTHORIZED, "请先登录");
        }
        return userId;
    }

    private static Map<String, String> cleanFacetMap(Map<String, String> raw) {
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, String> clean = new LinkedHashMap<>();
        raw.forEach((k, v) -> {
            if (StringUtils.hasText(k) && StringUtils.hasText(v)) {
                clean.put(k.trim(), v.trim());
            }
        });
        return clean;
    }

    private static List<String> cleanTags(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return Collections.emptyList();
        }
        return tags.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .toList();
    }

    private static String detectFormat(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return "other";
        }
        String ext = fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
        return SUPPORTED_FORMATS.contains(ext) ? ext : "other";
    }

    private static String extractExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return "";
        }
        String ext = fileName.substring(dot).toLowerCase(Locale.ROOT);
        return ext.length() <= 12 ? ext : "";
    }

    private static String resolveContentType(String format, String fallback) {
        return switch (format) {
            case "glb" -> "model/gltf-binary";
            case "mtl" -> "text/plain; charset=utf-8";
            case "zip" -> "application/zip";
            default -> StringUtils.hasText(fallback) ? fallback : "application/octet-stream";
        };
    }

    private static String writeJson(Object obj, String fallback) {
        try {
            return JSON.writeValueAsString(obj);
        } catch (JacksonException e) {
            log.warn("JSON 序列化失败，降级使用默认值", e);
            return fallback;
        }
    }

    private static List<String> readStringList(String json) {
        if (!StringUtils.hasText(json)) {
            return Collections.emptyList();
        }
        try {
            return JSON.readValue(json, STRING_LIST);
        } catch (JacksonException e) {
            return Collections.emptyList();
        }
    }

    private static Map<String, String> readStringMap(String json) {
        if (!StringUtils.hasText(json)) {
            return Collections.emptyMap();
        }
        try {
            return JSON.readValue(json, STRING_MAP);
        } catch (JacksonException e) {
            return Collections.emptyMap();
        }
    }

    private static List<ModelSchemaVO.OptionItem> readOptionList(String json) {
        if (!StringUtils.hasText(json)) {
            return Collections.emptyList();
        }
        try {
            return JSON.readValue(json, OPTION_LIST);
        } catch (JacksonException e) {
            return Collections.emptyList();
        }
    }
}
