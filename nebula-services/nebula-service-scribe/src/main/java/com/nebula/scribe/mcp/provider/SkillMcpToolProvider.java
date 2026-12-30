package com.nebula.scribe.mcp.provider;

import com.nebula.scribe.dto.ScribeSkillSaveRequest;
import com.nebula.scribe.mcp.spi.ScribeMcpInputSchema;
import com.nebula.scribe.mcp.spi.ScribeMcpScopes;
import com.nebula.scribe.mcp.spi.ScribeMcpToolArgs;
import com.nebula.scribe.mcp.spi.ScribeMcpToolContext;
import com.nebula.scribe.mcp.spi.ScribeMcpToolKind;
import com.nebula.scribe.mcp.spi.ScribeMcpToolProvider;
import com.nebula.scribe.mcp.spi.ScribeMcpToolSpec;
import com.nebula.scribe.service.ScribeSkillService;
import com.nebula.scribe.vo.ScribeSkillVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 制片技能与工作流规范（共享表 {@code ai_skill}）MCP 工具提供者（意图级收敛版 · 2 工具）
 * 1. {@code get_skills} 统一承接技能列表查询与单条详情/SKILL.md 导出
 * 2. {@code manage_skill} 统一承接 {@code SCRIBE_*} 技能的新建、局部修改、启停与删除
 *
 * @date: 2026-12-28 13:40:00
 * @author xiangqian
 */
@Component
@RequiredArgsConstructor
public class SkillMcpToolProvider implements ScribeMcpToolProvider {

    private final ScribeSkillService skillService;

    @Override
    public String groupId() {
        return "skills";
    }

    @Override
    public String groupName() {
        return "制片技能管理（ai_skill）";
    }

    @Override
    public String groupDescription() {
        return "管理与后台 Manager 共用的 ai_skill 表中的 SCRIBE_* 短剧制片规范技能，支持查询、新建、局部修改、启停与删除。";
    }

    @Override
    public int order() {
        return 58;
    }

    /**
     * 注册 2 个意图级制片技能 MCP 工具
     *
     * @param ctx MCP 公共上下文
     * @return 工具规范列表
     */
    @Override
    public List<ScribeMcpToolSpec> provide(ScribeMcpToolContext ctx) {
        return List.of(
                new ScribeMcpToolSpec(
                        "get_skills",
                        "查询制片技能列表或单条详情（ai_skill）",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "统一的制片技能只读查询工具："
                                + "1) 不传 skillCode：按 keyword/status/triggerType/includeAll 列出共享表 ai_skill 中的 SCRIBE_* 制片技能；"
                                + "2) 传入 skillCode（如 SCRIBE_I2V_MOTION_DIRECTOR 或 scribe-i2v-motion-director）：返回单条完整 Markdown 规范与绑定工具清单，传 includeSkillMd=true 附带标准 SKILL.md 文本。",
                        null,
                        ScribeMcpInputSchema.object()
                                .string("skillCode", "可选：技能编码或短目录名（传入返回单条详情，不传返回列表）")
                                .bool("includeSkillMd", "传 skillCode 时可选：是否额外返回带 YAML frontmatter 的完整 SKILL.md，默认 false")
                                .string("keyword", "列表模式可选：关键词筛选")
                                .integer("status", "列表模式可选：1=启用，0=停用", 0, 1)
                                .oneOf("triggerType", "列表模式可选：触发方式过滤", "ALL", "AUTO", "MANUAL")
                                .bool("includeAll", "列表模式可选：是否连同后台非 SCRIBE_* 技能一并只读列出，默认 false")
                                .build(),
                        args -> {
                            String code = args.string("skillCode");
                            if (StringUtils.hasText(code)) {
                                ScribeSkillVO vo = skillService.detail(code);
                                if (!args.bool("includeSkillMd", false)) {
                                    return vo;
                                }
                                Map<String, Object> out = new LinkedHashMap<>();
                                out.put("skill", vo);
                                out.put("skillMd", skillService.exportSkillMd(code));
                                return out;
                            }
                            return skillService.listSkills(
                                    args.string("keyword"),
                                    args.optionalInt("status"),
                                    args.string("triggerType"),
                                    args.bool("includeAll", false));
                        }
                ),

                new ScribeMcpToolSpec(
                        "manage_skill",
                        "新建、修改或删除制片技能（ai_skill）",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "统一的 SCRIBE_* 制片技能写入工具："
                                + "1) action=save：新建或局部更新技能（修改已有技能时未传入字段沿用原值，实时同步前端「制片技能」与后台 Manager）；"
                                + "2) action=delete：删除指定 SCRIBE_* 技能（若删除内置基线覆盖记录，会自动恢复为内置基线）。",
                        "严格限定 SCRIBE_* 前缀，禁止影响非写作台业务模块的后台技能。",
                        ScribeMcpInputSchema.object()
                                .oneOf("action", "操作类型", "save", "delete")
                                .string("skillCode", "技能编码（必须以 SCRIBE_ 开头，或传入 scribe-xxx 自动转大写下划线）")
                                .string("name", "save 可选：技能中文名称（新建必填，更新省略沿用原值）")
                                .string("description", "save 可选：技能简介与触发场景描述")
                                .string("instructions", "save 可选：技能指令正文 Markdown（新建必填，更新省略沿用原值）")
                                .oneOf("triggerType", "save 可选：AUTO 自动常驻 / MANUAL 按需调用", "AUTO", "MANUAL")
                                .strings("toolCodes", "save 可选：绑定的 MCP 工具编码列表")
                                .strings("mcpServerCodes", "save 可选：绑定的 MCP 服务器编码列表，默认 [\"nebula-scribe\"]")
                                .integer("sortNo", "save 可选：排序号（升序）", 0, 9999)
                                .integer("status", "save 可选：启停状态 1=启用，0=停用", 0, 1)
                                .string("remark", "save 可选：阶段或备注说明")
                                .required("action", "skillCode")
                                .build(),
                        args -> {
                            String action = args.requiredString("action");
                            return switch (action) {
                                case "save" -> saveSkillMerged(args, ctx);
                                case "delete" -> skillService.delete(args.requiredString("skillCode"));
                                default -> throw new IllegalArgumentException("不支持的 action: " + action + "，请传 save / delete");
                            };
                        }
                )
        );
    }

    private ScribeSkillVO saveSkillMerged(ScribeMcpToolArgs args, ScribeMcpToolContext ctx) {
        String code = args.requiredString("skillCode");
        ScribeSkillVO existing = null;
        try {
            existing = skillService.detail(code);
        } catch (Exception ignored) {
            // 新建技能时允许不存在
        }

        ScribeSkillSaveRequest req = new ScribeSkillSaveRequest();
        req.setSkillCode(code);
        req.setName(args.has("name") ? args.string("name") : (existing != null ? existing.getName() : null));
        req.setDescription(args.has("description") ? args.string("description") : (existing != null ? existing.getDescription() : null));
        req.setInstructions(args.has("instructions") ? args.string("instructions") : (existing != null ? existing.getInstructions() : null));
        req.setTriggerType(args.has("triggerType") ? args.string("triggerType") : (existing != null ? existing.getTriggerType() : "MANUAL"));
        req.setToolCodes(args.has("toolCodes") ? args.stringList("toolCodes") : (existing != null ? existing.getToolCodes() : null));
        req.setMcpServerCodes(args.has("mcpServerCodes") ? args.stringList("mcpServerCodes") : (existing != null ? existing.getMcpServerCodes() : null));
        req.setSortNo(args.has("sortNo") ? args.optionalInt("sortNo") : (existing != null ? existing.getSortNo() : 100));
        req.setStatus(args.has("status") ? args.optionalInt("status") : (existing != null ? existing.getStatus() : 1));
        req.setRemark(args.has("remark") ? args.string("remark") : (existing != null ? existing.getRemark() : null));

        ctx.validate(req);
        return skillService.save(req);
    }
}
