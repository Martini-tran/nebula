package com.nebula.commerce.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.nebula.commerce.dto.PromptFeedbackRequest;
import com.nebula.commerce.dto.PromptRenderRequest;
import com.nebula.commerce.entity.EcomAiPrompt;
import com.nebula.commerce.entity.EcomPromptFeedback;
import com.nebula.commerce.entity.EcomPromptMeta;
import com.nebula.commerce.mapper.EcomAiPromptMapper;
import com.nebula.commerce.mapper.EcomPromptFeedbackMapper;
import com.nebula.commerce.mapper.EcomPromptMetaMapper;
import com.nebula.commerce.vo.PromptRenderResultVO;
import com.nebula.commerce.vo.PromptTemplateVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 电商提示词工坊服务（读取 ai_prompt 中 ecom.* 模板 + ecom_prompt_meta 多维分类与反馈）
 */
@Service
@RequiredArgsConstructor
public class EcomPromptService {

    private static final Pattern VAR_PATTERN = Pattern.compile("\\{\\{\\s*([a-zA-Z0-9_.-]+)\\s*\\}\\}");

    private final EcomAiPromptMapper promptMapper;
    private final EcomPromptMetaMapper metaMapper;
    private final EcomPromptFeedbackMapper feedbackMapper;

    public List<PromptTemplateVO> listTemplates(String stage, String category, String style) {
        List<EcomAiPrompt> prompts = promptMapper.selectList(new LambdaQueryWrapper<EcomAiPrompt>()
                .likeRight(EcomAiPrompt::getPromptCode, "ecom.")
                .orderByAsc(EcomAiPrompt::getId));
        if (prompts.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, EcomPromptMeta> metaMap = metaMapper.selectList(new LambdaQueryWrapper<EcomPromptMeta>()
                        .likeRight(EcomPromptMeta::getPromptCode, "ecom."))
                .stream()
                .collect(Collectors.toMap(EcomPromptMeta::getPromptCode, Function.identity(), (a, b) -> a));

        List<PromptTemplateVO> result = new ArrayList<>();
        for (EcomAiPrompt p : prompts) {
            EcomPromptMeta meta = metaMap.get(p.getPromptCode());
            if (StringUtils.hasText(stage) && (meta == null || !stage.equals(meta.getStage()))) {
                continue;
            }
            if (StringUtils.hasText(category) && (meta == null || (!category.equals(meta.getCategory()) && !"general".equals(meta.getCategory())))) {
                continue;
            }
            if (StringUtils.hasText(style) && (meta == null || (!style.equals(meta.getStyle()) && !"general".equals(meta.getStyle())))) {
                continue;
            }
            result.add(PromptTemplateVO.builder()
                    .id(p.getId())
                    .promptCode(p.getPromptCode())
                    .name(p.getName())
                    .role(p.getRole())
                    .content(p.getContent())
                    .variables(p.getVariables())
                    .remark(p.getRemark())
                    .stage(meta != null ? meta.getStage() : "general")
                    .category(meta != null ? meta.getCategory() : "general")
                    .style(meta != null ? meta.getStyle() : "general")
                    .modelFamily(meta != null ? meta.getModelFamily() : "general")
                    .tags(meta != null ? meta.getTags() : "[]")
                    .negativePrompt(meta != null ? meta.getNegativePrompt() : null)
                    .status(meta != null ? meta.getStatus() : "active")
                    .activeVersion(meta != null ? meta.getActiveVersion() : 1)
                    .adoptedCount(meta != null ? meta.getAdoptedCount() : 0)
                    .rejectedCount(meta != null ? meta.getRejectedCount() : 0)
                    .refineCount(meta != null ? meta.getRefineCount() : 0)
                    .build());
        }
        return result;
    }

    public PromptRenderResultVO render(PromptRenderRequest req) {
        EcomAiPrompt prompt = promptMapper.selectOne(new LambdaQueryWrapper<EcomAiPrompt>()
                .eq(EcomAiPrompt::getPromptCode, req.getPromptCode()));
        if (prompt == null) {
            throw new IllegalArgumentException("未找到提示词模板: " + req.getPromptCode());
        }
        EcomPromptMeta meta = metaMapper.selectOne(new LambdaQueryWrapper<EcomPromptMeta>()
                .eq(EcomPromptMeta::getPromptCode, req.getPromptCode()));

        Map<String, String> vars = req.getVariables() != null ? req.getVariables() : Collections.emptyMap();
        String content = prompt.getContent() == null ? "" : prompt.getContent();
        Matcher matcher = VAR_PATTERN.matcher(content);
        StringBuffer sb = new StringBuffer();
        List<String> missing = new ArrayList<>();

        while (matcher.find()) {
            String key = matcher.group(1);
            String val = vars.get(key);
            if (val != null) {
                matcher.appendReplacement(sb, Matcher.quoteReplacement(val));
            } else {
                if (!missing.contains(key)) {
                    missing.add(key);
                }
                matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(0)));
            }
        }
        matcher.appendTail(sb);

        return PromptRenderResultVO.builder()
                .promptCode(prompt.getPromptCode())
                .name(prompt.getName())
                .versionNo(meta != null ? meta.getActiveVersion() : 1)
                .renderedPrompt(sb.toString())
                .negativePrompt(meta != null ? meta.getNegativePrompt() : null)
                .missingVariables(missing)
                .build();
    }

    public void recordFeedback(Long userId, PromptFeedbackRequest req) {
        EcomPromptMeta meta = metaMapper.selectOne(new LambdaQueryWrapper<EcomPromptMeta>()
                .eq(EcomPromptMeta::getPromptCode, req.getPromptCode()));

        EcomPromptFeedback fb = new EcomPromptFeedback();
        fb.setPromptCode(req.getPromptCode());
        fb.setVersionNo(meta != null ? meta.getActiveVersion() : 1);
        fb.setFeedbackType(req.getFeedbackType());
        fb.setIssueTag(req.getIssueTag());
        fb.setFeedbackText(req.getFeedbackText());
        fb.setProjectId(req.getProjectId());
        fb.setUserId(userId);
        feedbackMapper.insert(fb);

        if (meta != null) {
            switch (req.getFeedbackType()) {
                case "adopted" -> meta.setAdoptedCount((meta.getAdoptedCount() == null ? 0 : meta.getAdoptedCount()) + 1);
                case "rejected" -> meta.setRejectedCount((meta.getRejectedCount() == null ? 0 : meta.getRejectedCount()) + 1);
                case "refine_issue" -> meta.setRefineCount((meta.getRefineCount() == null ? 0 : meta.getRefineCount()) + 1);
                default -> { }
            }
            metaMapper.updateById(meta);
        }
    }
}
