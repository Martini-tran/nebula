package com.nebula.scribe.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.nebula.common.core.domain.R;
import com.nebula.scribe.dto.ModelAssetSaveRequest;
import com.nebula.scribe.dto.ModelAssetUsageCreateRequest;
import com.nebula.scribe.dto.ModelCategorySaveRequest;
import com.nebula.scribe.dto.ModelFacetSaveRequest;
import com.nebula.scribe.service.ScribeModelAssetService;
import com.nebula.scribe.vo.ModelAssetVO;
import com.nebula.scribe.vo.ModelSchemaVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 全局 3D 模型资产库控制器（含动态分类与多条件筛选维度 Schema 管理）
 */
@Slf4j
@RestController
@RequestMapping("/models")
@SaCheckLogin
@RequiredArgsConstructor
public class ModelAssetController {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final TypeReference<Map<String, List<String>>> FACET_QUERY_TYPE = new TypeReference<>() {
    };

    private final ScribeModelAssetService modelAssetService;

    // -------------------------------------------------------------------------
    // 动态分类与筛选维度 Schema
    // -------------------------------------------------------------------------

    @GetMapping("/schema")
    public R<ModelSchemaVO> getSchema(@RequestParam(defaultValue = "false") boolean includeDisabled) {
        return R.success(modelAssetService.getSchema(includeDisabled));
    }

    @PostMapping("/schema/categories")
    public R<ModelSchemaVO> saveCategory(@RequestBody @Valid ModelCategorySaveRequest req) {
        return R.success(modelAssetService.saveCategory(req));
    }

    @DeleteMapping("/schema/categories/{id}")
    public R<ModelSchemaVO> deleteCategory(@PathVariable Long id) {
        return R.success(modelAssetService.deleteCategory(id));
    }

    @PostMapping("/schema/facets")
    public R<ModelSchemaVO> saveFacet(@RequestBody @Valid ModelFacetSaveRequest req) {
        return R.success(modelAssetService.saveFacet(req));
    }

    @DeleteMapping("/schema/facets/{id}")
    public R<ModelSchemaVO> deleteFacet(@PathVariable Long id) {
        return R.success(modelAssetService.deleteFacet(id));
    }

    // -------------------------------------------------------------------------
    // 3D 模型资产 CRUD 与多格式文件管理
    // -------------------------------------------------------------------------

    @GetMapping
    public R<List<ModelAssetVO>> list(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String facetsJson,
            @RequestParam(required = false) String formats,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long workId,
            @RequestParam(required = false) Boolean onlyPreviewable) {
        Map<String, List<String>> facetMap = parseFacets(facetsJson);
        List<String> formatList = StringUtils.hasText(formats)
                ? Arrays.stream(formats.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .toList()
                : Collections.emptyList();
        return R.success(modelAssetService.listAssets(
                category, facetMap, formatList, keyword, workId, onlyPreviewable));
    }

    @GetMapping("/{id}")
    public R<ModelAssetVO> detail(@PathVariable Long id) {
        return R.success(modelAssetService.getDetail(id));
    }

    @PostMapping
    public R<ModelAssetVO> create(@RequestBody @Valid ModelAssetSaveRequest req) {
        return R.success(modelAssetService.createAsset(req));
    }

    @PutMapping("/{id}")
    public R<ModelAssetVO> update(@PathVariable Long id, @RequestBody @Valid ModelAssetSaveRequest req) {
        return R.success(modelAssetService.updateAsset(id, req));
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        modelAssetService.deleteAsset(id);
        return R.success();
    }

    @PostMapping("/{id}/cover")
    public R<ModelAssetVO> uploadCover(@PathVariable Long id, @RequestParam("file") MultipartFile file) {
        return R.success(modelAssetService.uploadCover(id, file));
    }

    @PostMapping("/{id}/files")
    public R<ModelAssetVO> uploadFiles(
            @PathVariable Long id,
            @RequestParam("files") List<MultipartFile> files,
            @RequestParam(value = "remarks", required = false) List<String> remarks) {
        return R.success(modelAssetService.uploadFiles(id, files, remarks));
    }

    @PutMapping("/{id}/files/{fileId}/preview")
    public R<ModelAssetVO> setPreviewFile(@PathVariable Long id, @PathVariable Long fileId) {
        return R.success(modelAssetService.setPreviewFile(id, fileId));
    }

    @DeleteMapping("/{id}/files/{fileId}")
    public R<ModelAssetVO> deleteFile(@PathVariable Long id, @PathVariable Long fileId) {
        return R.success(modelAssetService.deleteFile(id, fileId));
    }

    @PostMapping("/{id}/usages")
    public R<ModelAssetVO> addUsage(
            @PathVariable Long id,
            @RequestBody @Valid ModelAssetUsageCreateRequest req) {
        return R.success(modelAssetService.addUsage(id, req));
    }

    @DeleteMapping("/{id}/usages/{usageId}")
    public R<ModelAssetVO> deleteUsage(@PathVariable Long id, @PathVariable Long usageId) {
        return R.success(modelAssetService.deleteUsage(id, usageId));
    }

    private static Map<String, List<String>> parseFacets(String facetsJson) {
        if (!StringUtils.hasText(facetsJson)) {
            return Collections.emptyMap();
        }
        try {
            return JSON.readValue(facetsJson, FACET_QUERY_TYPE);
        } catch (JacksonException e) {
            log.warn("忽略非法 facetsJson 查询参数: {}", facetsJson);
            return Collections.emptyMap();
        }
    }
}
