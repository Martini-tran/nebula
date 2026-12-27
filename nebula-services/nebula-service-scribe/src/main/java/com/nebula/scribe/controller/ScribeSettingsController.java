package com.nebula.scribe.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.nebula.common.core.domain.R;
import com.nebula.scribe.dto.ScribeAiSettingsSaveRequest;
import com.nebula.scribe.dto.ScribeAiSettingsTestRequest;
import com.nebula.scribe.service.ScribeUserAiConfigService;
import com.nebula.scribe.vo.ScribeAiSettingsVO;
import com.nebula.scribe.vo.ScribeAiTestResultVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 写作台作者级 AI 与对象存储配置控制器
 * 1. 仅面向登录态作者开放，支持查看、保存、测试连通性与恢复系统默认配置
 * 2. 所有敏感凭证（API Key / AccessKey / SecretKey）仅下发脱敏掩码，绝不暴露明文
 *
 * @date: 2026-12-27 19:35:00
 * @author xiangqian
 */
@RestController
@RequestMapping("/settings/ai")
@SaCheckLogin
@RequiredArgsConstructor
public class ScribeSettingsController {

    /**
     * 作者级 AI 与对象存储配置服务
     */
    private final ScribeUserAiConfigService userAiConfigService;

    /**
     * 获取当前登录作者的 AI 模型、生图引擎与对象存储配置（含系统默认摘要）
     *
     * @return 脱敏配置视图
     */
    @GetMapping
    public R<ScribeAiSettingsVO> getMine() {
        return R.success(userAiConfigService.getMine());
    }

    /**
     * 保存或更新当前登录作者的自定义配置
     *
     * @param req 保存请求
     * @return 保存后的脱敏配置视图
     */
    @PutMapping
    public R<ScribeAiSettingsVO> saveMine(@Valid @RequestBody ScribeAiSettingsSaveRequest req) {
        return R.success(userAiConfigService.saveMine(req));
    }

    /**
     * 重置指定分区（或全部）配置并恢复系统默认
     *
     * @param section 重置范围：all / llm / image / storage
     * @return 重置后的配置视图
     */
    @PostMapping("/reset")
    public R<ScribeAiSettingsVO> resetMine(@RequestParam(value = "section", defaultValue = "all") String section) {
        return R.success(userAiConfigService.resetMine(section));
    }

    /**
     * 实时测试文本大模型、AI 生图或对象存储的连通性
     *
     * @param req 测试请求
     * @return 连通性探测结果
     */
    @PostMapping("/test")
    public R<ScribeAiTestResultVO> testConnection(@Valid @RequestBody ScribeAiSettingsTestRequest req) {
        return R.success(userAiConfigService.testConnection(req));
    }
}
