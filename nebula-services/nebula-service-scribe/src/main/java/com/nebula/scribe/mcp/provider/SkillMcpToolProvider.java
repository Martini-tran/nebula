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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 制片技能与工作流规范（共享表 {@code ai_skill}）MCP 工具提供者
 * 1. 向外部 AI 客户端（Codex / Claude Code / Cursor / Antigravity）开放 {@code SCRIBE_*} 技能的查询、新建、修改、启停与删除能力
 * 2. 所有写操作限定 {@code SCRIBE_*} 前缀，实时写入平台共享表 {@code ai_skill}，与前台「制片技能」及后台 Manager 双向同步
 *
 * @date: 2026-12-28 13:40:00
 * @author xiangqian
 */
@Component
@RequiredArgsConstructor
public class SkillMcpToolProvider implements ScribeMcpToolProvider {

    /**
     * 制片技能业务服务（读写共享表 ai_skill）
     */
    private final ScribeSkillService skillService;

    /**
     * 返回分组唯一标识
     *
     * @return 分组标识
     */
    @Override
    public String groupId() {
        return "skills";
    }

    /**
     * 返回分组中文名称
     *
     * @return 分组名称
     */
    @Override
    public String groupName() {
        return "制片技能管理（ai_skill）";
    }

    /**
     * 返回分组用途说明
     *
     * @return 分组描述
     */
    @Override
    public String groupDescription() {
        return "管理与后台 Manager 共用的 ai_skill 表中的 SCRIBE_* 短剧制片规范技能，支持查询、新建、局部修改、启停与删除，实时同步至前端「制片技能」页面与 MCP 只读资源。";
    }

    /**
     * 返回分组排序优先级
     *
     * @return 排序值
     */
    @Override
    public int order() {
        return 58;
    }

    /**
     * 注册 4 个制片技能 CRUD 工具
     *
     * @param ctx MCP 公共上下文
     * @return 工具规范列表
     */
    @Override
    public List<ScribeMcpToolSpec> provide(ScribeMcpToolContext ctx) {
        return List.of(
                new ScribeMcpToolSpec(
                        "list_skills",
                        "列出制片技能（ai_skill）",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "查询平台共享表 ai_skill 及内置的短剧制片规范技能（默认返回 SCRIBE_*，可传 includeAll=true 查看全平台技能），支持按关键词、状态与触发方式筛选。",
                        null,
                        ScribeMcpInputSchema.object()
                                .string("keyword", "可选关键词筛选（匹配编码、名称、描述、备注或正文）")
                                .integer("status", "可选状态过滤：1=启用，0=停用", 0, 1)
                                .oneOf("triggerType", "可选触发方式过滤", "ALL", "AUTO", "MANUAL")
                                .bool("includeAll", "是否连同后台其它非 SCRIBE_* 技能一并只读列出，默认 false")
                                .build(),
                        args -> skillService.listSkills(
                                args.string("keyword"),
                                args.optionalInt("status"),
                                args.string("triggerType"),
                                args.bool("includeAll", false))
                ),

                new ScribeMcpToolSpec(
                        "get_skill",
                        "获取单条制片技能详情与 SKILL.md",
                        ScribeMcpToolKind.READ,
                        ScribeMcpScopes.READ,
                        "按 skillCode（如 SCRIBE_I2V_MOTION_DIRECTOR）或短目录名（如 scribe-i2v-motion-director）读取完整 Markdown 规范、绑定 MCP 工具清单，并可选附带标准 SKILL.md 文本。",
                        null,
                        ScribeMcpInputSchema.object()
                                .string("skillCode", "技能编码或短目录名")
                                .bool("includeSkillMd", "是否额外返回带 YAML frontmatter 的完整 SKILL.md 字符串，默认 false")
                                .required("skillCode")
                                .build(),
                        args -> {
                            String code = args.requiredString("skillCode");
                            ScribeSkillVO vo = skillService.detail(code);
                            if (!args.bool("includeSkillMd", false)) {
                                return vo;
                            }
                            Map<String, Object> out = new LinkedHashMap<>();
                            out.put("skill", vo);
                            out.put("skillMd", skillService.exportSkillMd(code));
                            return out;
                        }
                ),

                new ScribeMcpToolSpec(
                        "save_skill",
                        "新建或修改制片技能（写入 ai_skill）",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "新建或更新一条 SCRIBE_* 制片技能写入平台共享表 ai_skill（实时同步前端「制片技能」页面、后台 Manager 与 MCP scribe://skills 资源）。修改已有技能时未传入的可选字段默认沿用原值。",
                        "仅允许增改 SCRIBE_* 前缀技能编码，不会越权影响后台其它业务模块的技能配置。",
                        ScribeMcpInputSchema.object()
                                .string("skillCode", "技能编码（必须以 SCRIBE_ 开头，或传入 scribe-xxx 自动转大写下划线）")
                                .string("name", "技能中文名称（新建时必填，更新时可省略沿用原值）")
                                .string("description", "技能简介与触发场景描述（写入 SKILL.md frontmatter）")
                                .string("instructions", "技能指令正文 Markdown（新建时必填，更新时可省略沿用原值）")
                                .oneOf("triggerType", "触发方式：AUTO 自动常驻 / MANUAL 按需调用", "AUTO", "MANUAL")
                                .strings("toolCodes", "绑定的 MCP 工具编码列表，如 [\"get_episode_pack\",\"select_shot_take\"]")
                                .strings("mcpServerCodes", "绑定的 MCP 服务器编码列表，默认 [\"nebula-scribe\"]")
                                .integer("sortNo", "排序号（升序展示）", 0, 9999)
                                .integer("status", "启停状态：1=启用，0=停用", 0, 1)
                                .string("remark", "阶段或备注说明")
                                .required("skillCode")
                                .build(),
                        args -> saveSkillMerged(args, ctx)
                ),

                new ScribeMcpToolSpec(
                        "delete_skill",
                        "删除制片技能（ai_skill）",
                        ScribeMcpToolKind.CHANGE,
                        ScribeMcpScopes.DRAMA_WRITE,
                        "从平台共享表 ai_skill 删除指定的 SCRIBE_* 制片技能；若删除的是 5 套内置基线的数据库覆盖记录，会自动恢复为系统内置基线（若想彻底禁用内置基线，请改用 save_skill 将 status 设为 0）。",
                        "严格校验 SCRIBE_* 前缀，禁止删除非写作台业务模块的后台技能。",
                        ScribeMcpInputSchema.object()
                                .string("skillCode", "待删除的技能编码（如 SCRIBE_AUDIO_MIXING）或短目录名")
                                .required("skillCode")
                                .build(),
                        args -> skillService.delete(args.requiredString("skillCode"))
                )
        );
    }

    /**
     * 合并既有技能字段并保存（支持修改时只传部分字段，如仅改 status 或 instructions）
     *
     * @param args MCP 工具入参
     * @param ctx  MCP 工具上下文
     * @return 保存后的技能视图
     */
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
