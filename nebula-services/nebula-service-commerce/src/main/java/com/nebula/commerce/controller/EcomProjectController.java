package com.nebula.commerce.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.nebula.commerce.dto.ApplyFormulaRequest;
import com.nebula.commerce.entity.EcomProject;
import com.nebula.commerce.entity.EcomShotTake;
import com.nebula.commerce.entity.EcomStoryboardShot;
import com.nebula.commerce.mapper.EcomProjectMapper;
import com.nebula.commerce.service.EcomStoryboardService;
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

import java.util.List;

/**
 * 带货视频项目、分镜脚本与 Take 池控制器
 */
@RestController
@RequestMapping("/projects")
@SaCheckLogin
@RequiredArgsConstructor
public class EcomProjectController {

    private final EcomProjectMapper projectMapper;
    private final EcomStoryboardService storyboardService;

    @GetMapping
    public R<List<EcomProject>> list() {
        return R.success(projectMapper.selectList(new LambdaQueryWrapper<EcomProject>()
                .eq(EcomProject::getUserId, StpUtil.getLoginIdAsLong())
                .orderByDesc(EcomProject::getUpdateTime)));
    }

    @PostMapping
    public R<EcomProject> create(@RequestBody EcomProject req) {
        req.setId(null);
        req.setUserId(StpUtil.getLoginIdAsLong());
        if (!StringUtils.hasText(req.getPlatform())) {
            req.setPlatform("douyin");
        }
        if (!StringUtils.hasText(req.getAspectRatio())) {
            req.setAspectRatio("9:16");
        }
        if (req.getTargetDurationSec() == null) {
            req.setTargetDurationSec(25);
        }
        if (!StringUtils.hasText(req.getStyle())) {
            req.setStyle("ecom_ugc");
        }
        if (!StringUtils.hasText(req.getComplianceStatus())) {
            req.setComplianceStatus("unchecked");
        }
        if (!StringUtils.hasText(req.getStage())) {
            req.setStage("draft");
        }
        projectMapper.insert(req);
        return R.success(req);
    }

    @GetMapping("/{id}")
    public R<EcomProject> detail(@PathVariable Long id) {
        return R.success(requireOwnedProject(id));
    }

    @PutMapping("/{id}")
    public R<EcomProject> update(@PathVariable Long id, @RequestBody EcomProject req) {
        requireOwnedProject(id);
        req.setId(id);
        req.setUserId(StpUtil.getLoginIdAsLong());
        projectMapper.updateById(req);
        return R.success(projectMapper.selectById(id));
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        requireOwnedProject(id);
        projectMapper.deleteById(id);
        return R.success();
    }

    @GetMapping("/{id}/shots")
    public R<List<EcomStoryboardShot>> listShots(@PathVariable Long id) {
        return R.success(storyboardService.listShots(StpUtil.getLoginIdAsLong(), id));
    }

    @PostMapping("/{id}/apply-formula")
    public R<List<EcomStoryboardShot>> applyFormula(@PathVariable Long id, @RequestBody ApplyFormulaRequest req) {
        return R.success(storyboardService.applyFormula(StpUtil.getLoginIdAsLong(), id, req));
    }

    @PutMapping("/{id}/shots")
    public R<List<EcomStoryboardShot>> saveShots(@PathVariable Long id, @RequestBody List<EcomStoryboardShot> shots) {
        return R.success(storyboardService.saveShots(StpUtil.getLoginIdAsLong(), id, shots));
    }

    @GetMapping("/{id}/shots/{shotId}/takes")
    public R<List<EcomShotTake>> listTakes(@PathVariable Long id, @PathVariable Long shotId) {
        return R.success(storyboardService.listTakes(StpUtil.getLoginIdAsLong(), id, shotId));
    }

    @PostMapping("/{id}/shots/{shotId}/takes")
    public R<EcomShotTake> addTake(@PathVariable Long id, @PathVariable Long shotId, @RequestBody EcomShotTake take) {
        return R.success(storyboardService.addTake(StpUtil.getLoginIdAsLong(), id, shotId, take));
    }

    @PutMapping("/{id}/shots/{shotId}/takes/{takeId}/select")
    public R<EcomStoryboardShot> selectTake(@PathVariable Long id, @PathVariable Long shotId, @PathVariable Long takeId) {
        return R.success(storyboardService.selectTake(StpUtil.getLoginIdAsLong(), id, shotId, takeId));
    }

    private EcomProject requireOwnedProject(Long id) {
        EcomProject project = projectMapper.selectOne(new LambdaQueryWrapper<EcomProject>()
                .eq(EcomProject::getId, id)
                .eq(EcomProject::getUserId, StpUtil.getLoginIdAsLong()));
        if (project == null) {
            throw new IllegalArgumentException("带货项目不存在或无权访问");
        }
        return project;
    }
}
