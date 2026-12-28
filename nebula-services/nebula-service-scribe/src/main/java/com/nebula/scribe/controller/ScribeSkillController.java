package com.nebula.scribe.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.nebula.common.core.domain.R;
import com.nebula.scribe.dto.ScribeSkillSaveRequest;
import com.nebula.scribe.service.ScribeSkillService;
import com.nebula.scribe.vo.ScribeSkillVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 写作台制片技能控制器（路径前缀 {@code /skills}，共享平台 {@code ai_skill} 表）
 * 1. 提供与 {@code nebula-service-manager} 后台技能管理双向实时同步的查询、新建/编辑与启停接口
 * 2. 提供免登录实时 UTF-8 {@code SKILL.md} 直出端点，方便外部 Codex / Claude Code / Cursor 直接拉取最新制片规范
 *
 * @date: 2026-12-28 12:06:00
 * @author xiangqian
 */
@RestController
@RequestMapping("/skills")
@RequiredArgsConstructor
public class ScribeSkillController {

    /**
     * UTF-8 纯文本媒体类型（与 GitHub Raw 对齐，确保浏览器直接打开中文不乱码）
     */
    private static final MediaType TEXT_PLAIN_UTF8 = new MediaType("text", "plain", StandardCharsets.UTF_8);

    /**
     * 制片技能业务服务
     */
    private final ScribeSkillService skillService;

    /**
     * 查询制片技能列表与统计概览
     *
     * @param keyword     可选关键词
     * @param status      可选状态过滤（0/1）
     * @param triggerType 可选触发方式过滤（AUTO/MANUAL）
     * @param includeAll  是否包含平台其它业务技能（默认 false 仅显示 SCRIBE_*）
     * @return 技能列表与概览统计
     */
    @GetMapping
    @SaCheckLogin
    public R<Map<String, Object>> list(@RequestParam(required = false) String keyword,
                                       @RequestParam(required = false) Integer status,
                                       @RequestParam(required = false) String triggerType,
                                       @RequestParam(defaultValue = "false") boolean includeAll) {
        return R.success(skillService.listSkills(keyword, status, triggerType, includeAll));
    }

    /**
     * 查询单条技能完整详情
     *
     * @param skillCode 技能编码或短目录名
     * @return 技能详情视图
     */
    @GetMapping("/{skillCode}")
    @SaCheckLogin
    public R<ScribeSkillVO> detail(@PathVariable String skillCode) {
        return R.success(skillService.detail(skillCode));
    }

    /**
     * 新建或更新 {@code SCRIBE_*} 技能（实时写入共享表 {@code ai_skill}）
     *
     * @param req 保存请求体
     * @return 保存后的技能详情
     */
    @PostMapping
    @SaCheckLogin
    public R<ScribeSkillVO> save(@Valid @RequestBody ScribeSkillSaveRequest req) {
        return R.success(skillService.save(req));
    }

    /**
     * 切换技能启用/停用状态
     *
     * @param skillCode 技能编码
     * @param body      含 {@code status}（0/1）的请求体
     * @return 更新后的技能详情
     */
    @PutMapping("/{skillCode}/status")
    @SaCheckLogin
    public R<ScribeSkillVO> toggleStatus(@PathVariable String skillCode,
                                         @RequestBody Map<String, Object> body) {
        Object raw = body != null ? body.get("status") : null;
        Integer status = raw instanceof Number n ? n.intValue() : (raw != null ? Integer.valueOf(String.valueOf(raw)) : 1);
        return R.success(skillService.toggleStatus(skillCode, status));
    }

    /**
     * 删除共享表 {@code ai_skill} 中指定的 {@code SCRIBE_*} 技能
     *
     * @param skillCode 技能编码或短目录名
     * @return 删除结果摘要
     */
    @DeleteMapping("/{skillCode}")
    @SaCheckLogin
    public R<Map<String, Object>> delete(@PathVariable String skillCode) {
        return R.success(skillService.delete(skillCode));
    }

    /**
     * 公开实时导出标准 {@code SKILL.md}（免登录，UTF-8 纯文本直出，直接反映 {@code ai_skill} 最新内容）
     *
     * @param skillCode 技能编码或短目录名（可带 {@code .md} 后缀）
     * @return 标准 {@code SKILL.md} 文本
     */
    @GetMapping("/public/{skillCode}")
    public ResponseEntity<String> publicSkillMd(@PathVariable String skillCode) {
        String content = skillService.exportSkillMd(skillCode);
        return ResponseEntity.ok()
                .contentType(TEXT_PLAIN_UTF8)
                .cacheControl(CacheControl.noCache())
                .body(content);
    }
}
