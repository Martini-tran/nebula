package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.ScribeSkillSaveRequest;
import com.nebula.scribe.entity.ScribeAiSkill;
import com.nebula.scribe.mapper.ScribeAiSkillMapper;
import com.nebula.scribe.service.ScribeSkillService;
import com.nebula.scribe.vo.ScribeSkillVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 写作台制片技能服务实现（共享平台表 {@code ai_skill}）
 * 1. 直接读写与 {@code nebula-service-manager} 共用的 {@code ai_skill} 表，并内置 5 套短剧视频工业化制片兜底规范
 * 2. 写操作严格限定 {@code SCRIBE_*} 编码前缀，保护后台其它业务技能；支持实时导出标准 {@code SKILL.md} 给外部 AI 客户端
 *
 * @date: 2026-12-28 12:04:00
 * @author xiangqian
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScribeSkillServiceImpl implements ScribeSkillService {

    /**
     * 写作台可写技能编码前缀（与后台其它业务技能隔离）
     */
    public static final String SCRIBE_PREFIX = "SCRIBE_";

    /**
     * 合法编码正则
     */
    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Z0-9_-]{4,64}$");

    /**
     * 合法触发方式集合
     */
    private static final Set<String> VALID_TRIGGERS = Set.of("AUTO", "MANUAL");

    /**
     * JSON 序列化器
     */
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * 5 套内置短剧制片规范技能（数据库同名编码优先覆盖）
     */
    private static final Map<String, BuiltinSkill> BUILTIN_SKILLS = initBuiltins();

    /**
     * 共享 AI 技能表 Mapper
     */
    private final ScribeAiSkillMapper skillMapper;

    /**
     * 查询写作台可用技能列表与概览统计
     *
     * @param keyword     可选关键词
     * @param status      可选状态过滤（0/1）
     * @param triggerType 可选触发方式过滤（AUTO/MANUAL）
     * @param includeAll  是否包含后台其它业务技能（只读展示）
     * @return 聚合结果映射
     */
    @Override
    public Map<String, Object> listSkills(String keyword, Integer status, String triggerType, boolean includeAll) {
        Map<String, ScribeSkillVO> merged = loadMergedSkills(includeAll);
        String kw = StringUtils.hasText(keyword) ? keyword.trim().toLowerCase(Locale.ROOT) : "";
        String trig = StringUtils.hasText(triggerType) ? triggerType.trim().toUpperCase(Locale.ROOT) : "";

        List<ScribeSkillVO> allSorted = merged.values().stream()
                .sorted(Comparator
                        .comparingInt((ScribeSkillVO s) -> s.getSortNo() != null ? s.getSortNo() : 999)
                        .thenComparing(ScribeSkillVO::getSkillCode))
                .toList();

        int enabledCount = 0;
        int autoCount = 0;
        int scribeCount = 0;
        List<ScribeSkillVO> filtered = new ArrayList<>();

        for (ScribeSkillVO vo : allSorted) {
            if (Integer.valueOf(1).equals(vo.getStatus())) {
                enabledCount++;
            }
            if ("AUTO".equals(vo.getTriggerType())) {
                autoCount++;
            }
            if (Boolean.TRUE.equals(vo.getEditable())) {
                scribeCount++;
            }
            if (status != null && !status.equals(vo.getStatus())) {
                continue;
            }
            if (!trig.isEmpty() && !"ALL".equals(trig) && !trig.equals(vo.getTriggerType())) {
                continue;
            }
            if (!kw.isEmpty() && !matchesKeyword(vo, kw)) {
                continue;
            }
            filtered.add(vo);
        }

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("total", allSorted.size());
        stats.put("filtered", filtered.size());
        stats.put("enabledCount", enabledCount);
        stats.put("autoCount", autoCount);
        stats.put("scribeCount", scribeCount);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", filtered);
        result.put("stats", stats);
        return result;
    }

    /**
     * 列出全部已启用的短剧制片技能（供 MCP {@code scribe://skills} 资源使用）
     *
     * @return 已启用技能列表
     */
    @Override
    public List<ScribeSkillVO> listEnabledScribeSkills() {
        return loadMergedSkills(false).values().stream()
                .filter(s -> Integer.valueOf(1).equals(s.getStatus()))
                .sorted(Comparator
                        .comparingInt((ScribeSkillVO s) -> s.getSortNo() != null ? s.getSortNo() : 999)
                        .thenComparing(ScribeSkillVO::getSkillCode))
                .toList();
    }

    /**
     * 按技能编码或短目录名查询单条技能详情
     *
     * @param skillCodeOrSlug 技能编码或短目录名
     * @return 技能详情视图
     */
    @Override
    public ScribeSkillVO detail(String skillCodeOrSlug) {
        String code = normalizeLookupCode(skillCodeOrSlug);
        ScribeAiSkill dbRow = selectByCodeSafely(code);
        if (dbRow != null) {
            return toVO(dbRow);
        }
        BuiltinSkill builtin = BUILTIN_SKILLS.get(code);
        if (builtin != null) {
            return toVO(builtin);
        }
        throw new BizException(HttpStatus.NOT_FOUND, "未找到指定技能: " + skillCodeOrSlug);
    }

    /**
     * 新建或更新 {@code SCRIBE_*} 技能至共享表 {@code ai_skill}
     *
     * @param req 保存请求体
     * @return 保存后的技能视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ScribeSkillVO save(ScribeSkillSaveRequest req) {
        if (req == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请求体不能为空");
        }
        String code = requireWritableScribeCode(req.getSkillCode());
        if (!StringUtils.hasText(req.getName())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "技能名称不能为空");
        }
        if (!StringUtils.hasText(req.getInstructions())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "技能指令正文不能为空");
        }

        String triggerType = StringUtils.hasText(req.getTriggerType())
                ? req.getTriggerType().trim().toUpperCase(Locale.ROOT)
                : "MANUAL";
        if (!VALID_TRIGGERS.contains(triggerType)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "triggerType 仅支持 AUTO 或 MANUAL");
        }

        List<String> tools = cleanStringList(req.getToolCodes());
        List<String> servers = cleanStringList(req.getMcpServerCodes());
        if (servers.isEmpty()) {
            servers = List.of("nebula-scribe");
        }
        int status = (req.getStatus() != null && req.getStatus() == 0) ? 0 : 1;
        int sortNo = req.getSortNo() != null ? req.getSortNo() : 100;

        ScribeAiSkill existing = selectByCodeSafely(code);
        if (existing == null) {
            ScribeAiSkill entity = new ScribeAiSkill();
            entity.setSkillCode(code);
            entity.setName(req.getName().trim());
            entity.setDescription(trimOrNull(req.getDescription()));
            entity.setInstructions(req.getInstructions().trim());
            entity.setTriggerType(triggerType);
            entity.setToolCodes(tools.isEmpty() ? null : JSON.writeValueAsString(tools));
            entity.setMcpServerCodes(JSON.writeValueAsString(servers));
            entity.setSortNo(sortNo);
            entity.setStatus(status);
            entity.setRemark(trimOrNull(req.getRemark()));
            skillMapper.insert(entity);
            log.info("写作台新增共享 ai_skill 技能, skillCode={}, id={}", code, entity.getId());
            return toVO(entity);
        }

        existing.setName(req.getName().trim());
        existing.setDescription(trimOrNull(req.getDescription()));
        existing.setInstructions(req.getInstructions().trim());
        existing.setTriggerType(triggerType);
        existing.setToolCodes(tools.isEmpty() ? null : JSON.writeValueAsString(tools));
        existing.setMcpServerCodes(JSON.writeValueAsString(servers));
        existing.setSortNo(sortNo);
        existing.setStatus(status);
        existing.setRemark(trimOrNull(req.getRemark()));
        skillMapper.updateById(existing);
        log.info("写作台更新共享 ai_skill 技能, skillCode={}, id={}, status={}", code, existing.getId(), status);
        return toVO(existing);
    }

    /**
     * 切换指定 {@code SCRIBE_*} 技能启停状态（若尚未落库则先将内置技能落库再更新状态）
     *
     * @param skillCode 技能编码
     * @param status    目标状态（0/1）
     * @return 更新后的技能视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ScribeSkillVO toggleStatus(String skillCode, Integer status) {
        String code = requireWritableScribeCode(skillCode);
        int targetStatus = (status != null && status == 0) ? 0 : 1;
        ScribeAiSkill existing = selectByCodeSafely(code);
        if (existing == null) {
            BuiltinSkill builtin = BUILTIN_SKILLS.get(code);
            if (builtin == null) {
                throw new BizException(HttpStatus.NOT_FOUND, "未找到技能: " + code);
            }
            ScribeSkillSaveRequest req = new ScribeSkillSaveRequest();
            req.setSkillCode(builtin.skillCode());
            req.setName(builtin.name());
            req.setDescription(builtin.description());
            req.setInstructions(builtin.instructions());
            req.setTriggerType(builtin.triggerType());
            req.setToolCodes(builtin.toolCodes());
            req.setMcpServerCodes(builtin.mcpServerCodes());
            req.setSortNo(builtin.sortNo());
            req.setStatus(targetStatus);
            req.setRemark(builtin.remark());
            return save(req);
        }
        existing.setStatus(targetStatus);
        skillMapper.updateById(existing);
        log.info("写作台切换共享 ai_skill 状态, skillCode={}, status={}", code, targetStatus);
        return toVO(existing);
    }

    /**
     * 从共享表 {@code ai_skill} 删除指定 {@code SCRIBE_*} 技能（严禁删除非 {@code SCRIBE_*} 后台技能）
     *
     * @param skillCode 技能编码或短目录名
     * @return 删除结果摘要
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> delete(String skillCode) {
        String code = requireWritableScribeCode(skillCode);
        ScribeAiSkill existing = selectByCodeSafely(code);
        if (existing == null) {
            if (BUILTIN_SKILLS.containsKey(code)) {
                throw new BizException(HttpStatus.BAD_REQUEST,
                        "该技能当前为系统内置基线（尚未落库覆盖），如需停用请将 status 设为 0");
            }
            throw new BizException(HttpStatus.NOT_FOUND, "未找到待删除的技能: " + code);
        }
        skillMapper.deleteById(existing.getId());
        boolean hasBuiltinFallback = BUILTIN_SKILLS.containsKey(code);
        log.info("写作台删除共享 ai_skill 技能, skillCode={}, id={}, revertedToBuiltin={}",
                code, existing.getId(), hasBuiltinFallback);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("deleted", true);
        out.put("skillCode", code);
        out.put("id", String.valueOf(existing.getId()));
        out.put("revertedToBuiltin", hasBuiltinFallback);
        out.put("message", hasBuiltinFallback
                ? "已删除数据库中的自定义覆盖记录，该编码已恢复为系统内置基线（如需彻底禁用可将 status 设为 0）"
                : "已从共享表 ai_skill 永久删除该制片技能");
        return out;
    }

    /**
     * 导出标准 Agent {@code SKILL.md} 文本（带 YAML frontmatter + Markdown 正文）
     *
     * @param skillCodeOrSlug 技能编码或短目录名
     * @return 标准 {@code SKILL.md} 内容
     */
    @Override
    public String exportSkillMd(String skillCodeOrSlug) {
        ScribeSkillVO vo = detail(skillCodeOrSlug);
        String desc = StringUtils.hasText(vo.getDescription()) ? vo.getDescription().replace("\n", " ").trim() : vo.getName();
        StringBuilder sb = new StringBuilder();
        sb.append("---\n");
        sb.append("name: ").append(vo.getSlug()).append("\n");
        sb.append("description: >-\n");
        sb.append("  ").append(desc).append("\n");
        sb.append("---\n\n");
        sb.append(vo.getInstructions() != null ? vo.getInstructions().trim() : "");
        sb.append("\n");
        return sb.toString();
    }

    // ----------------------------------------------------------------- 私有辅助方法

    /**
     * 合并加载内置短剧技能与共享表 {@code ai_skill} 记录（数据库优先）
     *
     * @param includeAll 是否包含非 {@code SCRIBE_*} 技能
     * @return 有序映射
     */
    private Map<String, ScribeSkillVO> loadMergedSkills(boolean includeAll) {
        Map<String, ScribeSkillVO> merged = new LinkedHashMap<>();
        for (BuiltinSkill b : BUILTIN_SKILLS.values()) {
            merged.put(b.skillCode(), toVO(b));
        }
        try {
            LambdaQueryWrapper<ScribeAiSkill> qw = new LambdaQueryWrapper<ScribeAiSkill>()
                    .orderByAsc(ScribeAiSkill::getSortNo)
                    .orderByAsc(ScribeAiSkill::getSkillCode);
            if (!includeAll) {
                qw.likeRight(ScribeAiSkill::getSkillCode, SCRIBE_PREFIX);
            }
            List<ScribeAiSkill> dbRows = skillMapper.selectList(qw);
            if (dbRows != null) {
                for (ScribeAiSkill row : dbRows) {
                    if (StringUtils.hasText(row.getSkillCode())) {
                        merged.put(row.getSkillCode(), toVO(row));
                    }
                }
            }
        } catch (Exception e) {
            log.warn("读取共享表 ai_skill 失败，已降级展示内置技能, reason={}", e.getMessage());
        }
        return merged;
    }

    /**
     * 安全按编码查询数据库记录
     *
     * @param code 技能编码
     * @return 实体或 null
     */
    private ScribeAiSkill selectByCodeSafely(String code) {
        try {
            return skillMapper.selectOne(
                    new LambdaQueryWrapper<ScribeAiSkill>()
                            .eq(ScribeAiSkill::getSkillCode, code)
                            .last("LIMIT 1"));
        } catch (Exception e) {
            log.warn("查询 ai_skill 单条记录失败，回退内置技能, skillCode={}, reason={}", code, e.getMessage());
            return null;
        }
    }

    /**
     * 将输入编码或短目录名规范化为数据库 {@code skill_code}
     *
     * @param raw 原始编码或短目录名（如 {@code scribe-drama-pipeline}）
     * @return 规范化编码（如 {@code SCRIBE_DRAMA_PIPELINE}）
     */
    private static String normalizeLookupCode(String raw) {
        if (!StringUtils.hasText(raw)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "skillCode 不能为空");
        }
        String trimmed = raw.trim();
        if (trimmed.endsWith(".md")) {
            trimmed = trimmed.substring(0, trimmed.length() - 3);
        }
        if (trimmed.startsWith("scribe-")) {
            return trimmed.replace('-', '_').toUpperCase(Locale.ROOT);
        }
        return trimmed;
    }

    /**
     * 校验可写技能编码（必须以 {@code SCRIBE_} 开头）
     *
     * @param raw 原始编码
     * @return 规范化大写编码
     */
    private static String requireWritableScribeCode(String raw) {
        String code = normalizeLookupCode(raw).toUpperCase(Locale.ROOT);
        if (!code.startsWith(SCRIBE_PREFIX) || !CODE_PATTERN.matcher(code).matches()) {
            throw new BizException(HttpStatus.BAD_REQUEST,
                    "写作台技能编码必须以 SCRIBE_ 开头，仅允许大写字母、数字、下划线或短横线（4~64 字符）");
        }
        return code;
    }

    /**
     * 将数据库实体转换为视图对象
     *
     * @param row 数据库实体
     * @return 技能 VO
     */
    private ScribeSkillVO toVO(ScribeAiSkill row) {
        ScribeSkillVO vo = new ScribeSkillVO();
        vo.setId(row.getId() != null ? String.valueOf(row.getId()) : null);
        vo.setSkillCode(row.getSkillCode());
        vo.setSlug(toSlug(row.getSkillCode()));
        vo.setName(row.getName());
        vo.setDescription(row.getDescription());
        vo.setInstructions(row.getInstructions());
        vo.setTriggerType(StringUtils.hasText(row.getTriggerType()) ? row.getTriggerType() : "MANUAL");
        vo.setToolCodes(parseJsonStringList(row.getToolCodes()));
        vo.setMcpServerCodes(parseJsonStringList(row.getMcpServerCodes()));
        vo.setSortNo(row.getSortNo() != null ? row.getSortNo() : 0);
        vo.setStatus(row.getStatus() != null ? row.getStatus() : 1);
        vo.setRemark(row.getRemark());
        vo.setSource("database");
        vo.setEditable(row.getSkillCode() != null && row.getSkillCode().startsWith(SCRIBE_PREFIX));
        vo.setUpdateTime(row.getUpdateTime());
        return vo;
    }

    /**
     * 将内置技能转换为视图对象
     *
     * @param b 内置技能记录
     * @return 技能 VO
     */
    private ScribeSkillVO toVO(BuiltinSkill b) {
        ScribeSkillVO vo = new ScribeSkillVO();
        vo.setId(null);
        vo.setSkillCode(b.skillCode());
        vo.setSlug(toSlug(b.skillCode()));
        vo.setName(b.name());
        vo.setDescription(b.description());
        vo.setInstructions(b.instructions());
        vo.setTriggerType(b.triggerType());
        vo.setToolCodes(b.toolCodes());
        vo.setMcpServerCodes(b.mcpServerCodes());
        vo.setSortNo(b.sortNo());
        vo.setStatus(1);
        vo.setRemark(b.remark());
        vo.setSource("builtin");
        vo.setEditable(true);
        vo.setUpdateTime(null);
        return vo;
    }

    /**
     * 将大写下划线编码转为小写短横线 Skill 目录名
     *
     * @param code 技能编码
     * @return 短目录名
     */
    private static String toSlug(String code) {
        if (!StringUtils.hasText(code)) {
            return "";
        }
        return code.trim().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    /**
     * 解析 JSON 字符串数组列
     *
     * @param rawJson 原始 JSON
     * @return 字符串列表
     */
    private List<String> parseJsonStringList(String rawJson) {
        if (!StringUtils.hasText(rawJson)) {
            return Collections.emptyList();
        }
        try {
            return JSON.readValue(rawJson, new TypeReference<List<String>>() {
            });
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    /**
     * 清洗并去重字符串数组
     *
     * @param list 原始列表
     * @return 清洗后的列表
     */
    private static List<String> cleanStringList(List<String> list) {
        if (list == null || list.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> set = new LinkedHashSet<>();
        for (String s : list) {
            if (StringUtils.hasText(s)) {
                set.add(s.trim());
            }
        }
        return new ArrayList<>(set);
    }

    /**
     * 匹配关键词
     *
     * @param vo 技能视图
     * @param kw 小写关键词
     * @return 是否命中
     */
    private static boolean matchesKeyword(ScribeSkillVO vo, String kw) {
        return contains(vo.getSkillCode(), kw)
                || contains(vo.getSlug(), kw)
                || contains(vo.getName(), kw)
                || contains(vo.getDescription(), kw)
                || contains(vo.getRemark(), kw)
                || contains(vo.getInstructions(), kw);
    }

    /**
     * 子串包含判断
     *
     * @param value 目标文本
     * @param kw    小写关键词
     * @return 是否包含
     */
    private static boolean contains(String value, String kw) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(kw);
    }

    /**
     * 空白裁剪
     *
     * @param raw 原始字符串
     * @return 裁剪结果或 null
     */
    private static String trimOrNull(String raw) {
        return StringUtils.hasText(raw) ? raw.trim() : null;
    }

    /**
     * 初始化 5 套内置短剧视频工业化制片规范技能
     *
     * @return 有序技能映射
     */
    private static Map<String, BuiltinSkill> initBuiltins() {
        Map<String, BuiltinSkill> map = new LinkedHashMap<>();

        register(map, new BuiltinSkill(
                "SCRIBE_DRAMA_PIPELINE",
                "短剧全流程总编导（G1~G4 闸门）",
                "Nebula Scribe 短剧视频工业化全流程总编导 Skill：串联定妆 → 拆镜 → 首帧抽卡审图 → 图生视频运镜 → 归档与多平台发行，严格执行 G1~G4 四道质量闸门与提示词工坊进化闭环。",
                """
                        # Nebula Scribe · 短剧全流程总编导（Master Pipeline）

                        执行任意阶段前，必须先摸清当前作品进度，严禁跳步出片。

                        ## 1. 专业子技能路由
                        - 阶段 0 · 视觉宪法与定妆：`SCRIBE_CASTING_DIRECTOR`（闸门 G1：定妆主图审图通过并锁组 `locked`）
                        - 阶段 1 · 导演级拆镜：`SCRIBE_STORYBOARD_DIRECTOR`（闸门 G2：黄金钩子/张力起伏/语速达标/100% 绑定定妆）
                        - 阶段 2 · 首帧抽卡与审图：`SCRIBE_KEYFRAME_QC`（闸门 G3：`includePreview=true` 亲眼审图 6 项硬指标并选 Take）
                        - 阶段 3~4 · 图生视频与归档：`SCRIBE_I2V_MOTION_DIRECTOR`（闸门 G4：动静分离防崩坏 + 永久转存 MinIO）

                        ## 2. 启动前态势感知
                        1. 调用 `get_work_bible(workId)` 与 `get_writing_context(workId)` 读取全剧画风圣经与最新角色状态。
                        2. 调用 `list_casting_groups(workId)` 与 `list_episodes(workId)` 定位最早未通过闸门的阶段并推进。

                        ## 3. 成本控制与单集收官复盘
                        - 单镜首帧抽卡最多 3 次，单镜视频最多 2~3 次；连续 2 次同类缺陷必须先改提示词或参考图。
                        - 成片完成后使用 `scribe.image.episode.cover` 生成 9:16 竖版封面（顶部 22% 留安全区），并调 `save_episode_distribution` 登记发行排期。
                        - 若本集累计同类缺陷 ≥ 2 条，调 `optimize_prompt_template` 生成 `vNext` 草稿供人工在「提示词工坊」审阅发布。
                        """,
                "AUTO",
                List.of("get_work_bible", "get_writing_context", "list_casting_groups", "list_episodes",
                        "generate_image", "save_episode_distribution", "optimize_prompt_template"),
                List.of("nebula-scribe"),
                10,
                "全流程入口 · 统筹 G1~G4 质量闸门"
        ));

        register(map, new BuiltinSkill(
                "SCRIBE_CASTING_DIRECTOR",
                "视觉定妆指导（阶段 0 · 闸门 G1）",
                "规范全剧画风圣经、角色「正脸锚点 → 多视角图生图」防跑脸流程、场景空镜（无人）与道具特写定妆标准、音色卡配置，以及 includePreview=true 审图锁组。",
                """
                        # Nebula Scribe · 视觉定妆指导（Stage 0 / Gate G1）

                        没有锁死定妆组，绝不进入分镜首帧制作。

                        ## 1. 锁定全剧画风圣经（Style Bible）
                        - 先调 `save_style_bible` 确立 `aspectRatio`（竖屏短剧 `9:16`）、正向画风基调（介质感 + 摄影风格 + 色彩影调）与全局负向词（排除多余手指、文字水印、多格拼贴）。

                        ## 2. 角色定妆铁律：先正脸锚点，再图生图扩视角
                        1. 先用 `scribe.image.casting.character` + `generate_casting_image(role="front", isPrimary=true)` 生成清晰正脸锚点图。
                        2. 生成全身立绘、三视图、侧颜、神态图时，**必须传 `referenceImageIds: [锚点图ID]`** 走图生图，确保同一张脸与服化道一致。
                        3. 同步调用 `save_character_voice` 配置声线与基准语速（字/秒）。

                        ## 3. 场景空镜与道具特写
                        - 场景定妆（`scribe.image.casting.location`）**严禁出现人物**，必须保持纯粹空镜，避免污染分镜角色。
                        - 核心道具（`scribe.image.casting.item`）出高精度特写明确材质纹理与磨损细节。

                        ## 4. 闸门 G1 亲眼审图与锁定
                        - 调用 `list_casting_groups(workId, groupId, includePreview=true)` 逐张核查五官一致、五指自然、无文字水印、场景无人，调用 `set_casting_primary_image` 选主图并把定妆组 `status` 锁为 `locked`。
                        """,
                "MANUAL",
                List.of("save_style_bible", "save_casting_group", "generate_casting_image",
                        "save_character_voice", "list_casting_groups", "set_casting_primary_image"),
                List.of("nebula-scribe"),
                20,
                "阶段 0 · 视觉宪法与定妆锁脸"
        ));

        register(map, new BuiltinSkill(
                "SCRIBE_STORYBOARD_DIRECTOR",
                "短剧分镜导演（阶段 1 · 闸门 G2）",
                "将小说章节拆解为高留存竖屏短剧分镜脚本，严格执行前 3 秒黄金钩子、单镜单动作时长、张力曲线起伏、台词语速公式、续接关系与定妆组 100% 绑定。",
                """
                        # Nebula Scribe · 短剧分镜导演（Stage 1 / Gate G2）

                        ## 1. 竖屏微短剧 6 条拆镜铁律
                        1. **黄金结构（60~90 秒 / 12~18 镜）**：S01 必须为 `hook`（前 3 秒强冲突/悬念，张力 ≥ 4）；严禁连续 3 镜 `tension <= 2`；末镜必须为 `cliffhanger`（强卡点）。
                        2. **单镜单动作**：单镜时长控制在 `3~6 秒`，每镜只做 1 个清晰物理动作，禁止塞入多段连续位移。
                        3. **台词语速防超标**：对白镜满足 `台词净字数 <= durationSec * speakingRate * 0.9`；实拍对口型（`lipsync`）限定 `closeup/medium_close/medium` 与 `static/push_in/pull_out`。
                        4. **景别交替**：避免连续 3 镜同景别，建立空间 → 互动 → 情绪特写交替推进。
                        5. **显式续接关系**：按需标注 `carry_tail`（首尾帧接力）、`shot_reverse`（正反打不跳轴）、`j_cut` / `l_cut`。
                        6. **100% 定妆绑定**：每镜填齐 `characterBindings`、`locationId`、`locationGroupId`、`sourceParagraphs` 与初始 `videoPrompt`。

                        ## 2. 闸门 G2 防覆盖与落库
                        - 已有镜头时先调 `get_episode_pack` 合并确认后再带 `overwrite=true` 调用 `save_episode_shots`。
                        """,
                "MANUAL",
                List.of("get_chapter", "get_episode_pack", "save_episode", "save_episode_shots"),
                List.of("nebula-scribe"),
                30,
                "阶段 1 · 黄金钩子与节奏体检"
        ));

        register(map, new BuiltinSkill(
                "SCRIBE_KEYFRAME_QC",
                "首帧制作与多模态审图质检（阶段 2 · 闸门 G3）",
                "规范分镜首帧生图提示词拼装、定妆参考图连贯控制、get_episode_pack(includePreview=true) 6 项硬指标亲眼审图、自动选 Take 及缺陷回流提示词工坊。",
                """
                        # Nebula Scribe · 首帧制作与多模态审图质检（Stage 2 / Gate G3）

                        **首帧质量 = 图生视频质量的天花板。**

                        ## 1. 首帧生图规范
                        - 调用 `get_prompt_template("scribe.image.storyboard.keyframe")` 获取当前生效模板；首帧提示词必须定格动作即将开始或情绪蓄势的瞬态，显式声明单幅完整、无多格、无字幕水印，9:16 底部 18% 留字幕安全区。
                        - 调用 `generate_storyboard_keyframe(useBoundReferences=true)` 串行或低并发（≤2）生成，重点镜建议抽 2 版 Take 对比。

                        ## 2. 闸门 G3：多模态亲眼审图 6 项硬指标
                        调用 `get_episode_pack(workId, episodeId, shotId, includePreview=true, allTakes=true)` 亲眼核查：
                        1. 手部与五指解剖自然（`hands_anatomy`）
                        2. 面部五官与主定妆锚点一致（`face_consistency`）
                        3. 景别构图吻合且留白合理（`composition`）
                        4. 光影色温符合画风圣经且镜间连贯（`lighting`）
                        5. 零乱码文字与水印（`text_artifact`）
                        6. 服化道造型跨镜统一（`style_drift`）

                        ## 3. 选主图与反馈进化闭环
                        - 选定最佳 Take 调用 `select_shot_take(..., nextStatus="keyframe_ready")`。
                        - 发现模板共性短板必须调用 `record_prompt_feedback` 沉淀至提示词工坊，驱动持续优化。
                        """,
                "MANUAL",
                List.of("get_prompt_template", "generate_storyboard_keyframe", "get_episode_pack",
                        "select_shot_take", "record_prompt_feedback"),
                List.of("nebula-scribe"),
                40,
                "阶段 2 · 多模态审图选主图闭环"
        ));

        register(map, new BuiltinSkill(
                "SCRIBE_I2V_MOTION_DIRECTOR",
                "图生视频运镜与防崩坏专家（阶段 3~4 · 闸门 G4）",
                "核心落地 I2V「动静分离」四段式公式、对口型镜安全运镜表、Kling/Seedance/Gemini Omni 语法速查、常见崩坏阶梯修复矩阵，以及 MinIO 永久归档规范。",
                """
                        # Nebula Scribe · 图生视频运镜与防崩坏专家（Stage 3~4 / Gate G4）

                        ## 1. 核心铁律：I2V「动静分离」四段式公式
                        **严禁重抄首帧已画好的外貌、服装与静态背景**（重抄会诱发面部融化与闪烁）。只写 4 段（60~140 字）：
                        `[主体单一物理动作] + [1~2 处次级物理微动态(发丝/雨滴/衣摆/光影)] + [单一明确运镜] + [节奏与防变形护栏]`

                        ## 2. 模板与模型路由
                        - 常规动作/氛围推镜：`scribe.video.i2v.cinematic`
                        - 实拍对口型（`lipsync`）：`scribe.video.i2v.dialogue`（仅 `static`/极缓 `push_in`，头转 ≤ 15°，禁大转身与大挥手）
                        - 大幅度走位/镜间接力：`scribe.video.i2v.transition`（优先首尾帧模式锁起止画面）

                        ## 3. 常见崩坏阶梯修复（单镜最多重试 3 次）
                        - 面部融化 → 删外貌静态词，改 `static` 或极缓 `push_in`
                        - 多手指/穿模 → 首帧改为手已握稳道具，减手部跨度或改首尾帧过渡
                        - 画面像 PPT 不动 → 补 1 个具体身体动词 + 1 个环境物理动态
                        - 镜头乱飞 → 删多余运镜词，一镜只留单一运镜

                        ## 4. 闸门 G4：永久归档 MinIO（严禁裸存外部临时链接）
                        - ≤15MB 视频或外部临时链接：调用 `upload_storyboard_media(persistToStorage=true, select=true, nextStatus="video_ready")` 永久转存并自动继承首帧封面。
                        - 15~100MB 本地高清视频：凭相同 `apikey` 走流式接口 `POST /api/scribe/media/works/{workId}/episodes/{episodeId}/shots/{shotId}/takes/upload`。
                        """,
                "MANUAL",
                List.of("get_prompt_template", "upload_storyboard_media", "append_shot_take",
                        "record_prompt_feedback", "optimize_prompt_template"),
                List.of("nebula-scribe"),
                50,
                "阶段 3~4 · 动静分离与 MinIO 归档"
        ));

        return Collections.unmodifiableMap(map);
    }

    /**
     * 注册单条内置技能
     *
     * @param map   目标映射
     * @param skill 技能记录
     */
    private static void register(Map<String, BuiltinSkill> map, BuiltinSkill skill) {
        map.put(skill.skillCode(), skill);
    }

    /**
     * 内置短剧制片规范技能记录
     *
     * @param skillCode      技能编码
     * @param name           技能名称
     * @param description    技能描述
     * @param instructions   指令正文（Markdown）
     * @param triggerType    触发方式
     * @param toolCodes      绑定工具编码列表
     * @param mcpServerCodes 绑定 MCP 服务编码列表
     * @param sortNo         排序号
     * @param remark         备注说明
     * @date: 2026-12-28 12:04:00
     * @author xiangqian
     */
    private record BuiltinSkill(
            /**
             * 技能编码
             */
            String skillCode,
            /**
             * 技能名称
             */
            String name,
            /**
             * 技能描述
             */
            String description,
            /**
             * 指令正文（Markdown）
             */
            String instructions,
            /**
             * 触发方式
             */
            String triggerType,
            /**
             * 绑定工具编码列表
             */
            List<String> toolCodes,
            /**
             * 绑定 MCP 服务器编码列表
             */
            List<String> mcpServerCodes,
            /**
             * 排序号
             */
            int sortNo,
            /**
             * 备注说明
             */
            String remark
    ) {
    }
}
