package com.nebula.commerce.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.nebula.commerce.entity.EcomBrand;
import com.nebula.commerce.entity.EcomScene;
import com.nebula.commerce.entity.EcomTalent;
import com.nebula.commerce.mapper.EcomBrandMapper;
import com.nebula.commerce.mapper.EcomSceneMapper;
import com.nebula.commerce.mapper.EcomTalentMapper;
import com.nebula.common.core.domain.R;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

/**
 * 品牌规范、带货达人与商业空镜场景资产控制器
 */
@RestController
@RequestMapping("/studio-assets")
@SaCheckLogin
@RequiredArgsConstructor
public class EcomStudioAssetController {

    private final EcomBrandMapper brandMapper;
    private final EcomTalentMapper talentMapper;
    private final EcomSceneMapper sceneMapper;

    // ---- Brands ----

    @GetMapping("/brands")
    public R<List<EcomBrand>> listBrands() {
        return R.success(brandMapper.selectList(new LambdaQueryWrapper<EcomBrand>()
                .eq(EcomBrand::getUserId, StpUtil.getLoginIdAsLong())
                .orderByDesc(EcomBrand::getUpdateTime)));
    }

    @PostMapping("/brands")
    public R<EcomBrand> createBrand(@RequestBody EcomBrand req) {
        req.setId(null);
        req.setUserId(StpUtil.getLoginIdAsLong());
        if (!StringUtils.hasText(req.getStatus())) {
            req.setStatus("active");
        }
        brandMapper.insert(req);
        return R.success(req);
    }

    @PutMapping("/brands/{id}")
    public R<EcomBrand> updateBrand(@PathVariable Long id, @RequestBody EcomBrand req) {
        req.setId(id);
        req.setUserId(StpUtil.getLoginIdAsLong());
        brandMapper.updateById(req);
        return R.success(brandMapper.selectById(id));
    }

    @DeleteMapping("/brands/{id}")
    public R<Void> deleteBrand(@PathVariable Long id) {
        brandMapper.delete(new LambdaQueryWrapper<EcomBrand>()
                .eq(EcomBrand::getId, id)
                .eq(EcomBrand::getUserId, StpUtil.getLoginIdAsLong()));
        return R.success();
    }

    // ---- Talents ----

    @GetMapping("/talents")
    public R<List<EcomTalent>> listTalents() {
        return R.success(talentMapper.selectList(new LambdaQueryWrapper<EcomTalent>()
                .eq(EcomTalent::getUserId, StpUtil.getLoginIdAsLong())
                .orderByDesc(EcomTalent::getUpdateTime)));
    }

    @PostMapping("/talents")
    public R<EcomTalent> createTalent(@RequestBody EcomTalent req) {
        req.setId(null);
        req.setUserId(StpUtil.getLoginIdAsLong());
        if (req.getSpeakingRate() == null) {
            req.setSpeakingRate(new BigDecimal("5.00"));
        }
        if (!StringUtils.hasText(req.getStatus())) {
            req.setStatus("draft");
        }
        talentMapper.insert(req);
        return R.success(req);
    }

    @PutMapping("/talents/{id}")
    public R<EcomTalent> updateTalent(@PathVariable Long id, @RequestBody EcomTalent req) {
        req.setId(id);
        req.setUserId(StpUtil.getLoginIdAsLong());
        talentMapper.updateById(req);
        return R.success(talentMapper.selectById(id));
    }

    @DeleteMapping("/talents/{id}")
    public R<Void> deleteTalent(@PathVariable Long id) {
        talentMapper.delete(new LambdaQueryWrapper<EcomTalent>()
                .eq(EcomTalent::getId, id)
                .eq(EcomTalent::getUserId, StpUtil.getLoginIdAsLong()));
        return R.success();
    }

    // ---- Scenes ----

    @GetMapping("/scenes")
    public R<List<EcomScene>> listScenes() {
        return R.success(sceneMapper.selectList(new LambdaQueryWrapper<EcomScene>()
                .eq(EcomScene::getUserId, StpUtil.getLoginIdAsLong())
                .orderByDesc(EcomScene::getUpdateTime)));
    }

    @PostMapping("/scenes")
    public R<EcomScene> createScene(@RequestBody EcomScene req) {
        req.setId(null);
        req.setUserId(StpUtil.getLoginIdAsLong());
        if (!StringUtils.hasText(req.getSceneType())) {
            req.setSceneType("studio");
        }
        if (!StringUtils.hasText(req.getStatus())) {
            req.setStatus("draft");
        }
        sceneMapper.insert(req);
        return R.success(req);
    }

    @PutMapping("/scenes/{id}")
    public R<EcomScene> updateScene(@PathVariable Long id, @RequestBody EcomScene req) {
        req.setId(id);
        req.setUserId(StpUtil.getLoginIdAsLong());
        sceneMapper.updateById(req);
        return R.success(sceneMapper.selectById(id));
    }

    @DeleteMapping("/scenes/{id}")
    public R<Void> deleteScene(@PathVariable Long id) {
        sceneMapper.delete(new LambdaQueryWrapper<EcomScene>()
                .eq(EcomScene::getId, id)
                .eq(EcomScene::getUserId, StpUtil.getLoginIdAsLong()));
        return R.success();
    }
}
