package com.nebula.commerce.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.nebula.commerce.entity.EcomProduct;
import com.nebula.commerce.entity.EcomProductAsset;
import com.nebula.commerce.mapper.EcomProductAssetMapper;
import com.nebula.commerce.mapper.EcomProductMapper;
import com.nebula.common.core.domain.R;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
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

import java.util.List;

/**
 * 商品 SPU/SKU 与锁形实拍资产控制器
 */
@RestController
@RequestMapping("/products")
@SaCheckLogin
@RequiredArgsConstructor
public class EcomProductController {

    private final EcomProductMapper productMapper;
    private final EcomProductAssetMapper assetMapper;

    @GetMapping
    public R<List<EcomProduct>> list(@RequestParam(required = false) String category,
                                     @RequestParam(required = false) String keyword) {
        Long userId = StpUtil.getLoginIdAsLong();
        LambdaQueryWrapper<EcomProduct> qw = new LambdaQueryWrapper<EcomProduct>()
                .eq(EcomProduct::getUserId, userId)
                .orderByDesc(EcomProduct::getUpdateTime);
        if (StringUtils.hasText(category)) {
            qw.eq(EcomProduct::getCategory, category);
        }
        if (StringUtils.hasText(keyword)) {
            qw.like(EcomProduct::getName, keyword);
        }
        return R.success(productMapper.selectList(qw));
    }

    @PostMapping
    public R<EcomProduct> create(@RequestBody EcomProduct req) {
        req.setId(null);
        req.setUserId(StpUtil.getLoginIdAsLong());
        if (!StringUtils.hasText(req.getCategory())) {
            req.setCategory("general");
        }
        if (!StringUtils.hasText(req.getStatus())) {
            req.setStatus("active");
        }
        productMapper.insert(req);
        return R.success(req);
    }

    @GetMapping("/{id}")
    public R<EcomProduct> detail(@PathVariable Long id) {
        EcomProduct product = requireOwnedProduct(id);
        return R.success(product);
    }

    @PutMapping("/{id}")
    public R<EcomProduct> update(@PathVariable Long id, @RequestBody EcomProduct req) {
        requireOwnedProduct(id);
        req.setId(id);
        req.setUserId(StpUtil.getLoginIdAsLong());
        productMapper.updateById(req);
        return R.success(productMapper.selectById(id));
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        requireOwnedProduct(id);
        productMapper.deleteById(id);
        return R.success();
    }

    @GetMapping("/{id}/assets")
    public R<List<EcomProductAsset>> listAssets(@PathVariable Long id) {
        requireOwnedProduct(id);
        return R.success(assetMapper.selectList(new LambdaQueryWrapper<EcomProductAsset>()
                .eq(EcomProductAsset::getProductId, id)
                .orderByDesc(EcomProductAsset::getIsPrimary)
                .orderByDesc(EcomProductAsset::getId)));
    }

    @PostMapping("/{id}/assets")
    @Transactional(rollbackFor = Exception.class)
    public R<EcomProductAsset> addAsset(@PathVariable Long id, @RequestBody EcomProductAsset asset) {
        EcomProduct product = requireOwnedProduct(id);
        asset.setId(null);
        asset.setUserId(StpUtil.getLoginIdAsLong());
        asset.setProductId(id);
        if (!StringUtils.hasText(asset.getAssetRole())) {
            asset.setAssetRole("white_bg_front");
        }
        boolean makePrimary = Integer.valueOf(1).equals(asset.getIsPrimary()) || product.getPrimaryAssetId() == null;
        if (makePrimary) {
            assetMapper.update(null, new LambdaUpdateWrapper<EcomProductAsset>()
                    .eq(EcomProductAsset::getProductId, id)
                    .set(EcomProductAsset::getIsPrimary, 0));
            asset.setIsPrimary(1);
        } else {
            asset.setIsPrimary(0);
        }
        assetMapper.insert(asset);

        if (makePrimary) {
            product.setPrimaryAssetId(asset.getId());
            product.setPrimaryImageUrl(asset.getImageUrl());
            productMapper.updateById(product);
        }
        return R.success(asset);
    }

    @PutMapping("/{id}/assets/{assetId}/primary")
    @Transactional(rollbackFor = Exception.class)
    public R<EcomProduct> setPrimaryAsset(@PathVariable Long id, @PathVariable Long assetId) {
        EcomProduct product = requireOwnedProduct(id);
        EcomProductAsset asset = assetMapper.selectById(assetId);
        if (asset == null || !id.equals(asset.getProductId())) {
            throw new IllegalArgumentException("商品资产不存在");
        }
        assetMapper.update(null, new LambdaUpdateWrapper<EcomProductAsset>()
                .eq(EcomProductAsset::getProductId, id)
                .set(EcomProductAsset::getIsPrimary, 0));
        asset.setIsPrimary(1);
        assetMapper.updateById(asset);

        product.setPrimaryAssetId(asset.getId());
        product.setPrimaryImageUrl(asset.getImageUrl());
        productMapper.updateById(product);
        return R.success(product);
    }

    @DeleteMapping("/{id}/assets/{assetId}")
    public R<Void> deleteAsset(@PathVariable Long id, @PathVariable Long assetId) {
        requireOwnedProduct(id);
        assetMapper.delete(new LambdaQueryWrapper<EcomProductAsset>()
                .eq(EcomProductAsset::getId, assetId)
                .eq(EcomProductAsset::getProductId, id));
        return R.success();
    }

    private EcomProduct requireOwnedProduct(Long id) {
        EcomProduct product = productMapper.selectOne(new LambdaQueryWrapper<EcomProduct>()
                .eq(EcomProduct::getId, id)
                .eq(EcomProduct::getUserId, StpUtil.getLoginIdAsLong()));
        if (product == null) {
            throw new IllegalArgumentException("商品不存在或无权访问");
        }
        return product;
    }
}
