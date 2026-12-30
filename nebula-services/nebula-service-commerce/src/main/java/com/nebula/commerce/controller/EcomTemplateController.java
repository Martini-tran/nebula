package com.nebula.commerce.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.nebula.commerce.dto.PromptFeedbackRequest;
import com.nebula.commerce.dto.PromptRenderRequest;
import com.nebula.commerce.entity.EcomFormulaTemplate;
import com.nebula.commerce.mapper.EcomFormulaTemplateMapper;
import com.nebula.commerce.service.EcomPromptService;
import com.nebula.commerce.vo.PromptRenderResultVO;
import com.nebula.commerce.vo.PromptTemplateVO;
import com.nebula.common.core.domain.R;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 爆款剧本公式库与电商提示词工坊控制器
 */
@RestController
@RequestMapping("/templates")
@SaCheckLogin
@RequiredArgsConstructor
public class EcomTemplateController {

    private final EcomFormulaTemplateMapper formulaMapper;
    private final EcomPromptService promptService;

    @GetMapping("/formulas")
    public R<List<EcomFormulaTemplate>> listFormulas(@RequestParam(required = false) String category,
                                                     @RequestParam(required = false) String style) {
        Long userId = StpUtil.getLoginIdAsLong();
        LambdaQueryWrapper<EcomFormulaTemplate> qw = new LambdaQueryWrapper<EcomFormulaTemplate>()
                .eq(EcomFormulaTemplate::getStatus, "active")
                .and(w -> w.eq(EcomFormulaTemplate::getSourceType, "builtin")
                        .or().eq(EcomFormulaTemplate::getOwnerUserId, userId))
                .orderByDesc(EcomFormulaTemplate::getUsageCount)
                .orderByAsc(EcomFormulaTemplate::getId);
        if (StringUtils.hasText(category)) {
            qw.in(EcomFormulaTemplate::getCategory, List.of("general", category));
        }
        if (StringUtils.hasText(style)) {
            qw.eq(EcomFormulaTemplate::getStyle, style);
        }
        return R.success(formulaMapper.selectList(qw));
    }

    @PostMapping("/formulas")
    public R<EcomFormulaTemplate> createFormula(@RequestBody EcomFormulaTemplate req) {
        req.setId(null);
        req.setSourceType("custom");
        req.setOwnerUserId(StpUtil.getLoginIdAsLong());
        if (!StringUtils.hasText(req.getStatus())) {
            req.setStatus("active");
        }
        if (!StringUtils.hasText(req.getAspectRatio())) {
            req.setAspectRatio("9:16");
        }
        formulaMapper.insert(req);
        return R.success(req);
    }

    @GetMapping("/prompts")
    public R<List<PromptTemplateVO>> listPrompts(@RequestParam(required = false) String stage,
                                                 @RequestParam(required = false) String category,
                                                 @RequestParam(required = false) String style) {
        return R.success(promptService.listTemplates(stage, category, style));
    }

    @PostMapping("/prompts/render")
    public R<PromptRenderResultVO> renderPrompt(@RequestBody @Valid PromptRenderRequest req) {
        return R.success(promptService.render(req));
    }

    @PostMapping("/prompts/feedback")
    public R<Void> recordFeedback(@RequestBody @Valid PromptFeedbackRequest req) {
        promptService.recordFeedback(StpUtil.getLoginIdAsLong(), req);
        return R.success();
    }
}
