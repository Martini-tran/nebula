package com.nebula.commerce.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.stp.StpUtil;
import com.nebula.commerce.dto.ComplianceCheckRequest;
import com.nebula.commerce.entity.EcomComplianceRule;
import com.nebula.commerce.service.EcomComplianceService;
import com.nebula.commerce.vo.ComplianceCheckResultVO;
import com.nebula.common.core.domain.R;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 电商广告法与平台合规检测控制器
 */
@RestController
@RequestMapping("/compliance")
@SaCheckLogin
@RequiredArgsConstructor
public class EcomComplianceController {

    private final EcomComplianceService complianceService;

    @GetMapping("/rules")
    public R<List<EcomComplianceRule>> listRules(@RequestParam(required = false) String platform,
                                                 @RequestParam(required = false) String category) {
        return R.success(complianceService.listActiveRules(platform, category));
    }

    @PostMapping("/check")
    public R<ComplianceCheckResultVO> checkText(@RequestBody @Valid ComplianceCheckRequest req) {
        return R.success(complianceService.checkText(req.getText(), req.getPlatform(), req.getCategory()));
    }

    @PostMapping("/projects/{projectId}/check")
    public R<ComplianceCheckResultVO> checkProject(@PathVariable Long projectId) {
        return R.success(complianceService.checkProject(StpUtil.getLoginIdAsLong(), projectId));
    }
}
