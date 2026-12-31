package com.nebula.scribe.service;

import com.nebula.scribe.dto.ModelAssetSaveRequest;
import com.nebula.scribe.dto.ModelAssetUsageCreateRequest;
import com.nebula.scribe.dto.ModelCategorySaveRequest;
import com.nebula.scribe.dto.ModelFacetSaveRequest;
import com.nebula.scribe.vo.ModelAssetVO;
import com.nebula.scribe.vo.ModelSchemaVO;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 全局 3D 模型资产库服务接口（含动态分类/筛选维度 Schema 管理）
 */
public interface ScribeModelAssetService {

    ModelSchemaVO getSchema(boolean includeDisabled);

    ModelSchemaVO saveCategory(ModelCategorySaveRequest req);

    ModelSchemaVO deleteCategory(Long id);

    ModelSchemaVO saveFacet(ModelFacetSaveRequest req);

    ModelSchemaVO deleteFacet(Long id);

    List<ModelAssetVO> listAssets(String category,
                                  Map<String, List<String>> facets,
                                  List<String> formats,
                                  String keyword,
                                  Long workId,
                                  Boolean onlyPreviewable);

    ModelAssetVO getDetail(Long id);

    ModelAssetVO createAsset(ModelAssetSaveRequest req);

    ModelAssetVO updateAsset(Long id, ModelAssetSaveRequest req);

    void deleteAsset(Long id);

    ModelAssetVO uploadCover(Long assetId, MultipartFile coverFile);

    ModelAssetVO uploadFiles(Long assetId, List<MultipartFile> files, List<String> remarks);

    ModelAssetVO setPreviewFile(Long assetId, Long fileId);

    ModelAssetVO deleteFile(Long assetId, Long fileId);

    ModelAssetVO addUsage(Long assetId, ModelAssetUsageCreateRequest req);

    ModelAssetVO deleteUsage(Long assetId, Long usageId);
}
