package com.nebula.commerce.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.nebula.commerce.entity.EcomComplianceRule;
import com.nebula.commerce.entity.EcomProduct;
import com.nebula.commerce.entity.EcomProject;
import com.nebula.commerce.entity.EcomStoryboardShot;
import com.nebula.commerce.mapper.EcomComplianceRuleMapper;
import com.nebula.commerce.mapper.EcomProductMapper;
import com.nebula.commerce.mapper.EcomProjectMapper;
import com.nebula.commerce.mapper.EcomStoryboardShotMapper;
import com.nebula.commerce.vo.ComplianceCheckResultVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * 电商广告法与平台合规扫描服务
 */
@Service
@RequiredArgsConstructor
public class EcomComplianceService {

    private final EcomComplianceRuleMapper ruleMapper;
    private final EcomProjectMapper projectMapper;
    private final EcomProductMapper productMapper;
    private final EcomStoryboardShotMapper shotMapper;
    private final JsonMapper jsonMapper;

    public List<EcomComplianceRule> listActiveRules(String platform, String category) {
        String p = StringUtils.hasText(platform) ? platform : "douyin";
        String c = StringUtils.hasText(category) ? category : "general";
        return ruleMapper.selectList(new LambdaQueryWrapper<EcomComplianceRule>()
                .eq(EcomComplianceRule::getStatus, 1)
                .in(EcomComplianceRule::getPlatform, List.of("all", p))
                .in(EcomComplianceRule::getCategory, List.of("general", c))
                .orderByAsc(EcomComplianceRule::getId));
    }

    public ComplianceCheckResultVO checkText(String text, String platform, String category) {
        List<EcomComplianceRule> rules = listActiveRules(platform, category);
        List<ComplianceCheckResultVO.Issue> issues = scanText(text, null, rules);
        return buildResult(issues);
    }

    public ComplianceCheckResultVO checkProject(Long userId, Long projectId) {
        EcomProject project = projectMapper.selectOne(new LambdaQueryWrapper<EcomProject>()
                .eq(EcomProject::getId, projectId)
                .eq(EcomProject::getUserId, userId));
        if (project == null) {
            throw new IllegalArgumentException("项目不存在或无权访问");
        }
        String category = "general";
        if (project.getProductId() != null) {
            EcomProduct product = productMapper.selectById(project.getProductId());
            if (product != null && StringUtils.hasText(product.getCategory())) {
                category = product.getCategory();
            }
        }
        List<EcomComplianceRule> rules = listActiveRules(project.getPlatform(), category);
        List<EcomStoryboardShot> shots = shotMapper.selectList(new LambdaQueryWrapper<EcomStoryboardShot>()
                .eq(EcomStoryboardShot::getProjectId, projectId)
                .isNull(EcomStoryboardShot::getVariantId)
                .orderByAsc(EcomStoryboardShot::getSeqNo));

        List<ComplianceCheckResultVO.Issue> allIssues = new ArrayList<>();
        for (EcomStoryboardShot shot : shots) {
            String combined = safe(shot.getVoiceoverText()) + "\n" + safe(shot.getOnScreenText());
            List<ComplianceCheckResultVO.Issue> shotIssues = scanText(combined, shot.getSeqNo(), rules);
            allIssues.addAll(shotIssues);
            shot.setComplianceFlagsJson(toJson(shotIssues));
            shotMapper.updateById(shot);
        }

        ComplianceCheckResultVO result = buildResult(allIssues);
        project.setComplianceStatus(result.getStatus());
        project.setComplianceReport(toJson(result));
        projectMapper.updateById(project);
        return result;
    }

    private List<ComplianceCheckResultVO.Issue> scanText(String text, Integer shotSeq, List<EcomComplianceRule> rules) {
        List<ComplianceCheckResultVO.Issue> issues = new ArrayList<>();
        if (!StringUtils.hasText(text)) {
            return issues;
        }
        for (EcomComplianceRule rule : rules) {
            if (StringUtils.hasText(rule.getPattern()) && text.contains(rule.getPattern())) {
                issues.add(ComplianceCheckResultVO.Issue.builder()
                        .ruleId(rule.getId())
                        .shotSeq(shotSeq)
                        .pattern(rule.getPattern())
                        .severity(rule.getSeverity())
                        .reason(rule.getReason())
                        .safeAlternative(rule.getSafeAlternative())
                        .build());
            }
        }
        return issues;
    }

    private ComplianceCheckResultVO buildResult(List<ComplianceCheckResultVO.Issue> issues) {
        int blockCount = (int) issues.stream().filter(i -> "block".equalsIgnoreCase(i.getSeverity())).count();
        int warnCount = issues.size() - blockCount;
        String status = blockCount > 0 ? "blocked" : (warnCount > 0 ? "warning" : "passed");
        return ComplianceCheckResultVO.builder()
                .passed(blockCount == 0)
                .status(status)
                .blockCount(blockCount)
                .warnCount(warnCount)
                .issues(issues)
                .build();
    }

    private String safe(String s) {
        return s == null ? "" : s;
    }

    private String toJson(Object value) {
        try {
            return jsonMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "[]";
        }
    }
}
