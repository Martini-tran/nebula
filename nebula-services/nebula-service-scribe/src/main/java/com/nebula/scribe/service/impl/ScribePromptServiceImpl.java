package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.nebula.common.ai.util.AiTemplateUtils;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.entity.ScribeAiPrompt;
import com.nebula.scribe.mapper.ScribeAiPromptMapper;
import com.nebula.scribe.service.ScribePromptService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 写作台公共 AI 提示词模板服务实现
 * 1. 直接复用平台共享表 {@code ai_prompt} 与 {@link AiTemplateUtils#render} 占位符引擎，支持在后台管理端或 MCP 热更新
 * 2. 内置 7 套短剧生图与写作辅助标准模板，库中未配置时自动兜底，避免空表阻断创作流程
 *
 * @date: 2026-12-26 19:16:00
 * @author xiangqian
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScribePromptServiceImpl implements ScribePromptService {

    /**
     * 写作台专属提示词编码前缀（防止 MCP 越权覆盖平台其它模块提示词）
     */
    public static final String SCRIBE_PREFIX = "scribe.";

    /**
     * 合法消息角色集合
     */
    private static final Set<String> VALID_ROLES = Set.of("system", "user", "assistant");

    /**
     * JSON 序列化器（解析与回写 variables 列）
     */
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * 内置写作台默认模板注册表（按顺序展示，数据库同名编码优先覆盖）
     */
    private static final Map<String, BuiltinTemplate> BUILTIN_TEMPLATES = initBuiltins();

    /**
     * 平台共享提示词表 Mapper
     */
    private final ScribeAiPromptMapper promptMapper;

    /**
     * 列出写作台可用的提示词模板（合并数据库记录与内置默认模板）
     *
     * @param prefix  编码前缀（为空默认 {@code scribe.}）
     * @param keyword 可选关键词
     * @return 模板摘要列表
     */
    @Override
    public List<Map<String, Object>> listTemplates(String prefix, String keyword) {
        String effectivePrefix = StringUtils.hasText(prefix) ? prefix.trim() : SCRIBE_PREFIX;
        String kw = StringUtils.hasText(keyword) ? keyword.trim().toLowerCase(Locale.ROOT) : "";

        Map<String, Map<String, Object>> merged = new LinkedHashMap<>();
        // 1. 先载入匹配前缀的内置模板
        for (BuiltinTemplate builtin : BUILTIN_TEMPLATES.values()) {
            if (builtin.promptCode().startsWith(effectivePrefix)) {
                merged.put(builtin.promptCode(), toView(builtin));
            }
        }
        // 2. 再用数据库 ai_prompt 同名或扩展记录覆盖/追加
        LambdaQueryWrapper<ScribeAiPrompt> qw = new LambdaQueryWrapper<ScribeAiPrompt>()
                .likeRight(ScribeAiPrompt::getPromptCode, effectivePrefix)
                .orderByAsc(ScribeAiPrompt::getPromptCode);
        List<ScribeAiPrompt> dbRows = promptMapper.selectList(qw);
        if (dbRows != null) {
            for (ScribeAiPrompt row : dbRows) {
                merged.put(row.getPromptCode(), toView(row));
            }
        }

        List<Map<String, Object>> results = new ArrayList<>();
        for (Map<String, Object> item : merged.values()) {
            if (kw.isEmpty() || matchesKeyword(item, kw)) {
                results.add(item);
            }
        }
        return results;
    }

    /**
     * 按编码查询单个提示词模板，若传入变量则一并渲染返回
     *
     * @param promptCode 提示词编码
     * @param variables  可选模板变量映射
     * @return 模板详情视图
     */
    @Override
    public Map<String, Object> getAndRender(String promptCode, Map<String, Object> variables) {
        if (!StringUtils.hasText(promptCode)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "提示词编码 promptCode 不能为空");
        }
        String code = promptCode.trim();
        ScribeAiPrompt dbRow = promptMapper.selectOne(
                new LambdaQueryWrapper<ScribeAiPrompt>().eq(ScribeAiPrompt::getPromptCode, code).last("LIMIT 1"));

        Map<String, Object> view;
        if (dbRow != null) {
            view = toView(dbRow);
        } else {
            BuiltinTemplate builtin = BUILTIN_TEMPLATES.get(code);
            if (builtin == null) {
                throw new BizException(HttpStatus.NOT_FOUND, "未找到提示词模板: " + code);
            }
            view = toView(builtin);
        }

        if (variables != null && !variables.isEmpty()) {
            String rawContent = String.valueOf(view.getOrDefault("content", ""));
            view.put("renderedContent", AiTemplateUtils.render(rawContent, variables));
        }
        return view;
    }

    /**
     * 新建或更新 {@code scribe.*} 提示词模板到共享表 {@code ai_prompt}
     *
     * @param promptCode 提示词编码
     * @param name       模板名称
     * @param role       角色
     * @param content    模板正文
     * @param variables  变量声明
     * @param remark     备注
     * @return 保存后的模板视图
     */
    @Override
    public Map<String, Object> saveTemplate(String promptCode,
                                            String name,
                                            String role,
                                            String content,
                                            List<Map<String, Object>> variables,
                                            String remark) {
        if (!StringUtils.hasText(promptCode)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "promptCode 不能为空");
        }
        String code = promptCode.trim();
        if (!code.startsWith(SCRIBE_PREFIX) || code.length() > 64) {
            throw new BizException(HttpStatus.BAD_REQUEST, "写作台提示词编码必须以 scribe. 开头且不超过 64 字符");
        }
        if (!StringUtils.hasText(content)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "提示词正文 content 不能为空");
        }
        String normalizedRole = StringUtils.hasText(role) ? role.trim().toLowerCase(Locale.ROOT) : "user";
        if (!VALID_ROLES.contains(normalizedRole)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "role 仅支持 system / user / assistant");
        }

        String variablesJson = variables != null ? JSON.writeValueAsString(variables) : null;
        ScribeAiPrompt existing = promptMapper.selectOne(
                new LambdaQueryWrapper<ScribeAiPrompt>().eq(ScribeAiPrompt::getPromptCode, code).last("LIMIT 1"));

        if (existing == null) {
            ScribeAiPrompt entity = new ScribeAiPrompt();
            entity.setPromptCode(code);
            entity.setName(StringUtils.hasText(name) ? name.trim() : code);
            entity.setRole(normalizedRole);
            entity.setContent(content.trim());
            entity.setVariables(variablesJson);
            entity.setRemark(StringUtils.hasText(remark) ? remark.trim() : null);
            promptMapper.insert(entity);
            log.info("写作台新增公共提示词模板, promptCode={}, id={}", code, entity.getId());
            return toView(entity);
        }

        if (StringUtils.hasText(name)) {
            existing.setName(name.trim());
        }
        existing.setRole(normalizedRole);
        existing.setContent(content.trim());
        if (variables != null) {
            existing.setVariables(variablesJson);
        }
        if (remark != null) {
            existing.setRemark(remark.trim());
        }
        promptMapper.updateById(existing);
        log.info("写作台更新公共提示词模板, promptCode={}, id={}", code, existing.getId());
        return toView(existing);
    }

    /**
     * 将数据库实体转为标准视图 Map
     *
     * @param row 数据库实体
     * @return 视图 Map
     */
    private Map<String, Object> toView(ScribeAiPrompt row) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", row.getId() != null ? String.valueOf(row.getId()) : null);
        map.put("promptCode", row.getPromptCode());
        map.put("name", row.getName());
        map.put("role", row.getRole());
        map.put("content", row.getContent());
        map.put("variables", parseVariables(row.getVariables()));
        map.put("remark", row.getRemark());
        map.put("source", "database");
        map.put("updateTime", row.getUpdateTime() != null ? row.getUpdateTime().toString() : null);
        return map;
    }

    /**
     * 将内置模板转为标准视图 Map
     *
     * @param builtin 内置模板记录
     * @return 视图 Map
     */
    private Map<String, Object> toView(BuiltinTemplate builtin) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", null);
        map.put("promptCode", builtin.promptCode());
        map.put("name", builtin.name());
        map.put("role", builtin.role());
        map.put("content", builtin.content());
        map.put("variables", builtin.variables());
        map.put("remark", builtin.remark());
        map.put("source", "builtin");
        map.put("updateTime", null);
        return map;
    }

    /**
     * 解析数据库 JSON 数组形式的变量声明
     *
     * @param rawJson 原始 JSON 字符串
     * @return 变量声明列表
     */
    private List<Map<String, Object>> parseVariables(String rawJson) {
        if (!StringUtils.hasText(rawJson)) {
            return Collections.emptyList();
        }
        try {
            return JSON.readValue(rawJson, new TypeReference<List<Map<String, Object>>>() {
            });
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    /**
     * 判断模板视图是否命中关键词搜索
     *
     * @param item 模板视图
     * @param kw   小写关键词
     * @return 是否命中
     */
    private static boolean matchesKeyword(Map<String, Object> item, String kw) {
        return contains(item.get("promptCode"), kw)
                || contains(item.get("name"), kw)
                || contains(item.get("remark"), kw)
                || contains(item.get("content"), kw);
    }

    /**
     * 判断对象字符串是否包含指定小写子串
     *
     * @param value 目标对象
     * @param kw    小写关键词
     * @return 是否包含
     */
    private static boolean contains(Object value, String kw) {
        return value != null && String.valueOf(value).toLowerCase(Locale.ROOT).contains(kw);
    }

    /**
     * 构建写作台 7 套默认提示词模板（覆盖定妆生图、分镜首帧、剧集封面与写作记忆）
     *
     * @return 有序模板映射
     */
    private static Map<String, BuiltinTemplate> initBuiltins() {
        Map<String, BuiltinTemplate> map = new LinkedHashMap<>();

        register(map, new BuiltinTemplate(
                "scribe.image.casting.character",
                "人物视觉定妆生图提示词模板",
                "user",
                """
                        画幅 {{aspect_ratio}}，单幅高质量短剧角色定妆参考图，非拼贴、无文字、无水印。
                        全剧画风基调：{{style_prompt}}
                        角色姓名与定位：{{character_name}}（{{group_name}}）
                        外貌与服化道细节：{{appearance_prompt}}
                        镜头与构图要求：{{shot_role_guidance}}
                        光影与背景：{{lighting_background}}
                        一致性要求：{{consistency_instruction}}
                        """,
                List.of(
                        varSpec("aspect_ratio", "目标画幅（如 9:16、3:4、1:1）", true),
                        varSpec("style_prompt", "全剧画风圣经正向词", true),
                        varSpec("character_name", "角色姓名", true),
                        varSpec("group_name", "定妆造型组名称（如 常服定妆）", false),
                        varSpec("appearance_prompt", "年龄、五官特征、发型、服装材质与配饰细节", true),
                        varSpec("shot_role_guidance", "当前视角要求（正面特写 / 三视图 / 全身立绘 / 侧颜 / 神态）", true),
                        varSpec("lighting_background", "布光方向与素色/氛围背景描述", false),
                        varSpec("consistency_instruction", "参考图编辑一致性约束（图生图时填写）", false)
                ),
                "供 Codex 与视觉定妆页生成角色正脸锚点图及多视角一致图时使用"
        ));

        register(map, new BuiltinTemplate(
                "scribe.image.casting.location",
                "场景环境定妆生图提示词模板",
                "user",
                """
                        画幅 {{aspect_ratio}}，单幅电影级短剧场景概念参考图，无文字、无水印、画面无人。
                        全剧画风基调：{{style_prompt}}
                        场景名称与空间结构：{{location_name}} — {{scene_architecture}}
                        气候时段与布光：{{time_weather_lighting}}
                        镜头机位与构图纵深：{{camera_composition}}
                        """,
                List.of(
                        varSpec("aspect_ratio", "目标画幅（9:16 / 16:9）", true),
                        varSpec("style_prompt", "全剧画风圣经正向词", true),
                        varSpec("location_name", "场景地点名称", true),
                        varSpec("scene_architecture", "建筑风格、材质、陈设与前景中景远景层次", true),
                        varSpec("time_weather_lighting", "时间段、天气、主光源与色温对比", true),
                        varSpec("camera_composition", "机位高度、焦段与人物预留通道构图", false)
                ),
                "供 Codex 与视觉定妆页生成空镜场景基准图与时段光影参考图"
        ));

        register(map, new BuiltinTemplate(
                "scribe.image.casting.item",
                "关键道具特写定妆生图提示词模板",
                "user",
                """
                        画幅 {{aspect_ratio}}，单幅电影级关键道具高精度特写参考图，无文字、无水印。
                        全剧画风基调：{{style_prompt}}
                        道具名称与结构：{{item_name}} — {{item_detail}}
                        材质纹理与磨损细节：{{material_wear}}
                        陈列环境与浅景深光影：{{lighting_setup}}
                        """,
                List.of(
                        varSpec("aspect_ratio", "目标画幅", true),
                        varSpec("style_prompt", "全剧画风圣经正向词", true),
                        varSpec("item_name", "道具名称", true),
                        varSpec("item_detail", "外形比例、雕刻花纹与结构特征", true),
                        varSpec("material_wear", "金属/玉石/布料质感、划痕与包浆细节", true),
                        varSpec("lighting_setup", "摆放位置、局部高光与浅景深氛围", false)
                ),
                "供 Codex 与视觉定妆页生成核心道具特写参考图"
        ));

        register(map, new BuiltinTemplate(
                "scribe.image.storyboard.keyframe",
                "短剧分镜首帧生图提示词模板",
                "user",
                """
                        画幅 {{aspect_ratio}}，单幅电影级短剧分镜关键帧，无字幕、无水印、非多格漫画。
                        全剧画风圣经：{{style_prompt}}
                        镜头语言：{{shot_size}}，{{camera_angle}}，{{camera_move}} 起始构图。
                        出场人物与造型一致性：{{character_visuals}}
                        所在场景与光影氛围：{{location_lighting}}
                        核心画面动作与情绪焦点：{{visual_action}}
                        道具与细节呼应：{{props_detail}}
                        """,
                List.of(
                        varSpec("aspect_ratio", "目标画幅（短剧默认 9:16）", true),
                        varSpec("style_prompt", "全剧画风圣经正向词", true),
                        varSpec("shot_size", "景别（特写/近景/中景/全景/远景）", true),
                        varSpec("camera_angle", "机位角度（平视/仰拍/俯拍/过肩/倾斜）", true),
                        varSpec("camera_move", "运镜意图（推镜/拉镜/横摇/跟拍等）", false),
                        varSpec("character_visuals", "出场角色动作神态与参考图一致约束", false),
                        varSpec("location_lighting", "场景空间、光线色温与体积雾/雨雪氛围", true),
                        varSpec("visual_action", "这一帧最抓眼的瞬间动作与戏剧张力", true),
                        varSpec("props_detail", "关键道具位置与视觉焦点", false)
                ),
                "供 Codex 在拆完分镜后撰写高质量生图提示词，再配合 generate_storyboard_keyframe 生成首帧并回写 Takes"
        ));

        register(map, new BuiltinTemplate(
                "scribe.image.episode.cover",
                "短剧单集竖版封面海报生图提示词模板",
                "user",
                """
                        画幅 9:16，短剧高点击率竖版主视觉封面海报，电影级戏剧张力，画面中不要自带任何文字或 Logo（顶部 22% 留出干净深色/柔光安全区以便后期加标题花字）。
                        全剧画风圣经：{{style_prompt}}
                        本集核心冲突画面：{{climax_visual}}
                        核心主角情绪特写与站位：{{hero_focus}}
                        色彩对比与视觉钩子：{{color_hook}}
                        """,
                List.of(
                        varSpec("style_prompt", "全剧画风圣经正向词", true),
                        varSpec("climax_visual", "本集最炸裂的冲突或悬念瞬间画面", true),
                        varSpec("hero_focus", "主角神态、眼神与姿态构图", true),
                        varSpec("color_hook", "强冷暖对比或悬疑氛围色", false)
                ),
                "供 Codex 生成短剧单集 9:16 竖版封面图并直传发行记录"
        ));

        register(map, new BuiltinTemplate(
                "scribe.writing.system",
                "写作台 AI 续写与润色系统提示词",
                "system",
                """
                        你是 Nebula Scribe 长篇小说协作写作顾问，擅长保持长篇连载的文风一致、人物不 OOC、伏笔严密呼应。
                        请严格遵守以下四层作品记忆约束：
                        {{memory_context}}
                        本次风格指令：{{style_hint}}
                        """,
                List.of(
                        varSpec("memory_context", "L0 文风圣经 + L1 章节滚动摘要 + L2 伏笔与角色状态 + L3 语义召回", true),
                        varSpec("style_hint", "本次写作风格约束", false)
                ),
                "站内 AI 写作辅助通用系统模板"
        ));

        register(map, new BuiltinTemplate(
                "scribe.memory.extract",
                "章节正文提炼 L1/L2 记忆卡提示词",
                "system",
                """
                        你是长篇小说连载记忆总编。请阅读指定章节正文，提炼结构化 JSON，包含：
                        1. summary（120-260字剧情摘要）
                        2. keyEvents（核心事件数组）
                        3. characterChanges（人物状态/伤势/立场变化）
                        4. newForeshadowings（新埋设伏笔）
                        5. resolvedForeshadowings（回收旧伏笔）
                        6. nextChapterHook（章尾钩子）
                        仅输出合法 JSON，不附加解释。
                        """,
                Collections.emptyList(),
                "供章节一键提炼记忆或 Codex 批量整理全书记忆使用"
        ));

        register(map, new BuiltinTemplate(
                "scribe.storyboard.split",
                "短剧分镜拆镜导演模板",
                "user",
                """
                        你是资深竖屏微短剧执行导演。请基于以下信息将目标章节拆解为高留存短剧分镜清单：
                        - 作品与目标集：workId={{work_id}}，episodeId={{episode_id}}（目标画幅 {{aspect_ratio}}，目标集长 {{target_duration_sec}} 秒）
                        - 原文与背景要求：{{chapter_focus}}

                        【执行步骤】
                        1. 先调用 get_work_bible、get_drama_context(workId, episodeId) 与 list_casting_groups 获取画风圣经、已定妆角色/场景与章节原文。
                        2. 严格遵守短剧节奏法则：
                           - S01 必须在前 3 秒抛出强冲突/强悬念「黄金钩子（hook）」；
                           - 避免连续 3 镜低张力（tension <= 2），中段必须有明确冲突升级或反转；
                           - 末镜必须给「集尾卡点（cliffhanger）」；
                           - 按角色音色卡语速控制单镜台词字数，避免语速超标。
                        3. 每个镜头显式绑定出场角色（characterBindings）与场景定妆组（locationGroupId），并填写可直接出图的 visualAction 与 videoPrompt。
                        4. 若本集已有旧镜头，先评估合并再带 overwrite=true 调用 save_episode 落库。
                        """,
                List.of(
                        varSpec("work_id", "作品ID", true),
                        varSpec("episode_id", "分镜集ID（新建前可留空）", false),
                        varSpec("aspect_ratio", "目标画幅（默认 9:16）", false),
                        varSpec("target_duration_sec", "目标单集时长秒数（默认 75）", false),
                        varSpec("chapter_focus", "指定改编章节标题、核心爽点或特殊改编要求", false)
                ),
                "供 Claude / Cursor / Codex 通过 MCP 原生 Prompt 快捷呼出短剧分镜拆镜工作流"
        ));

        register(map, new BuiltinTemplate(
                "scribe.review.consistency",
                "一致性防吃书与多模态审图评审模板",
                "user",
                """
                        你是 Nebula Scribe 总编审与视觉监制。请对作品 workId={{work_id}}（重点范围：{{review_scope}}）执行「防吃书 + 多模态亲眼审图」双维度评审：

                        【一、文本与设定防吃书核查】
                        1. 调用 get_work_bible 与 get_writing_context 读取 L0 文风圣经、L1 章节滚动摘要、L2 未回收伏笔与角色状态。
                        2. 若涉及多章核查，按需调用 search_work_memory 检索关键道具、伤势、时间线与人物立场，列出所有潜在吃书/OOC/时间线矛盾及修复建议。

                        【二、多模态亲眼审图与主图选定（可选）】
                        3. 若需评审定妆照：调用 list_casting_groups(workId, includePreview=true) 查看缩略图，检查五官一致性、服饰材质与构图，对最佳版本调用 save_casting(action='set_primary_image') 设为主图。
                        4. 若需评审分镜多版 Take（如 S01 的多张抽卡）：调用 get_drama_context(workId, episodeId, shotId, includePreview=true, allTakes=true) 亲眼对比各版构图、人物脸部与手部细节（排查多手指/畸变），直接调用 save_shot_media(action='select_take') 选定最佳版本入片。
                        5. 评审补充要求：{{extra_criteria}}
                        """,
                List.of(
                        varSpec("work_id", "作品ID", true),
                        varSpec("review_scope", "评审范围（如 第1-5章 / 第1集 S01-S06 / 全部角色定妆）", true),
                        varSpec("extra_criteria", "额外重点关注项（如 手部细节、服化道连贯性、伏笔回收）", false)
                ),
                "供 Claude / Cursor / Codex 呼出一致性防吃书核查与多模态审图选主图闭环"
        ));

        register(map, new BuiltinTemplate(
                "scribe.video.i2v.cinematic",
                "电影感图生视频动静分离运镜模板",
                "user",
                """
                        严格基于首帧画面自然延续运动，不重复改写人物外貌与背景陈设，单镜时长 {{duration_sec}} 秒。
                        主体单一核心动作：{{subject_motion}}
                        次级物理微动态反馈：{{physics_detail}}
                        单一明确运镜：{{camera_motion}}
                        节奏与稳定护栏：{{pacing_tone}}，保持人物五官、手部五指结构、服装材质与建筑透视全程稳定，无面部融化、无闪烁、无多余文字与突兀剪辑。
                        """,
                List.of(
                        varSpec("duration_sec", "目标视频时长（秒，建议 4~5）", true),
                        varSpec("subject_motion", "主体 1 个具体可观测物理动作（禁止堆砌多段连续动作）", true),
                        varSpec("physics_detail", "发丝/雨滴/衣摆/光影等 1~2 处自然物理微动态", false),
                        varSpec("camera_motion", "单一明确运镜（如 缓慢平滑推镜 / 固定三脚架机位 / 匀速缓拉）", true),
                        varSpec("pacing_tone", "动作速度与电影质感基调（如 慢速克制、24fps 电影级自然运动）", false)
                ),
                "遵循「动静分离」铁律的通用图生视频（Kling / Seedance / Gemini Omni）提示词模板"
        ));

        register(map, new BuiltinTemplate(
                "scribe.video.i2v.dialogue",
                "短剧实拍对口型稳态表演视频模板",
                "user",
                """
                        严格基于首帧近景/特写稳态延续，单镜时长 {{duration_sec}} 秒，人物自然说出台词并保持情绪克制真实。
                        说话情绪与微表情变化：{{expression_shift}}
                        口型与头部细微姿态：自然清晰的说话口型节奏，伴随轻微眨眼、眼神聚焦与小幅呼吸起伏（头部转角控制在 15 度以内，避免大转身或剧烈手部动作）。
                        环境微动态：{{ambient_motion}}
                        镜头稳定约束：{{camera_motion}}（优先固定机位或极缓推镜），高度锁死人物五官与参考首帧一致，无嘴部畸变、无面部融化、无字幕水印。
                        """,
                List.of(
                        varSpec("duration_sec", "镜头时长（秒，须满足台词字数 <= 时长*语速*0.9）", true),
                        varSpec("expression_shift", "说话过程中的细微神态与眼神变化", true),
                        varSpec("ambient_motion", "背景微光、发丝轻动或前景虚化微动态", false),
                        varSpec("camera_motion", "安全运镜（固定三脚架机位 / 极缓平滑推镜）", true)
                ),
                "专为实拍对口型（lipsync）镜头设计的防崩脸稳态图生视频模板"
        ));

        register(map, new BuiltinTemplate(
                "scribe.video.i2v.transition",
                "首尾帧接力与大幅度动作过渡视频模板",
                "user",
                """
                        以给定首帧为起点、目标尾帧为终点，在 {{duration_sec}} 秒内完成自然连贯的物理过渡运动。
                        主体位移或道具变化轨迹：{{transition_path}}
                        运镜衔接方式：{{camera_bridge}}
                        物理连贯与光影过渡：{{lighting_continuity}}
                        防穿帮约束：人物比例、服装褶皱与核心道具结构全程连贯平滑演进，严禁中途瞬移、物体凭空消失、多肢体或画面融化变形。
                        """,
                List.of(
                        varSpec("duration_sec", "过渡时长（秒，建议 5）", true),
                        varSpec("transition_path", "从首帧到尾帧的主体走位、视线或道具动作路径", true),
                        varSpec("camera_bridge", "首尾帧之间的平滑运镜轨迹（如 匀速跟拍 / 平滑横摇衔接）", true),
                        varSpec("lighting_continuity", "光影色温与景深过渡细节", false)
                ),
                "供 carry_tail 首尾帧接力或大幅度走位/道具切换镜头使用，降低视频幻觉"
        ));

        register(map, new BuiltinTemplate(
                "scribe.video.policy.general",
                "视频生成通用防拒审策略",
                "user",
                """
                        请将下方原始视频提示词按「视频模型通用防拒审策略（适用于 Veo / 可灵 / Seedance 等）」进行合规改写，确保既保留电影张力又不触发安全拦截：
                        原始视频提示词：{{raw_prompt}}
                        关联台词（可选）：{{dialogue}}

                        【改写规则】
                        1. 暴力血腥借位：严禁出现鲜血喷溅、刀剑入体、割喉、血肉模糊、尸体特写、窒息掐脖等直白描述；改用电影化借位手法（寒光一闪、衣摆飘落、人物骤缩瞳孔特写、剪影后退、器物落地碎裂）。
                        2. 危险动作与自残规避：严禁描绘自伤、跳楼、纵火细节或危险化学品操作；改用远景剪影、象征性空镜或动作结果留白。
                        3. 人物与版权安全：严禁出现真实明星姓名、真实政治人物、未成年人受伤害画面或敏感服装暴露描述。
                        4. 负向安全护栏：在输出末尾保留「画面克制电影质感，无血腥、无暴力特写、无低俗暴露、无水印文字」。
                        """,
                List.of(
                        varSpec("raw_prompt", "待合规改写的原始视频提示词", true),
                        varSpec("dialogue", "可选镜头台词，用于联合排查语义风险", false)
                ),
                "视频模型通用防拒审策略（Veo / Kling / Seedance），用影视借位手法替代高危画面描述"
        ));

        register(map, new BuiltinTemplate(
                "scribe.video.policy.douyin",
                "抖音 / 红果短剧过审策略",
                "user",
                """
                        请将下方原始视频提示词按「抖音 / 红果竖屏短剧平台过审策略」进行合规优化：
                        原始视频提示词：{{raw_prompt}}
                        关联台词（可选）：{{dialogue}}

                        【改写规则】
                        1. 强爽点不过线：保留短剧高冲突与反转张力，但所有肢体冲突须转为克制推搡、兵器格挡、气场对峙或眼神压迫，禁止殴打流血、极端霸凌与以暴制暴特写。
                        2. 服化道与低俗红线：避免衣衫不整、过度暴露、亲密床戏或性暗示动作；情感戏优先用眼神拉丝、手部轻触、逆光剪影表达。
                        3. 价值观与敏感元素：避免宣扬极端拜金、歧视、迷信封建仪式特写或抹黑公职/医护/军警职业形象。
                        4. 字幕与台词清洁：对高危台词词眼做合理化柔化，画面保持干净无违规文字与医疗/金融诱导信息。
                        """,
                List.of(
                        varSpec("raw_prompt", "待优化的原始视频提示词", true),
                        varSpec("dialogue", "可选镜头台词", false)
                ),
                "适配抖音短剧与红果短剧的审核红线，在保留强冲突爽点的同时降低平台驳回率"
        ));

        register(map, new BuiltinTemplate(
                "scribe.video.policy.wechat",
                "微信视频号过审策略",
                "user",
                """
                        请将下方原始视频提示词按「微信视频号稳健过审策略」进行合规改写：
                        原始视频提示词：{{raw_prompt}}
                        关联台词（可选）：{{dialogue}}

                        【改写规则】
                        1. 情绪与节奏更克制：减少歇斯底里嘶吼、恶意羞辱、家庭极端对立与惊悚吓人跳脸特写，改用冷峻克制的表演和细腻微表情推进冲突。
                        2. 惊悚恐怖降级：避免鬼魅特写、阴森灵异仪式、血色光影与令人不适的畸形画面；悬疑氛围改用冷暖光影对比、雨夜窗影、空镜悬念营造。
                        3. 画面端庄合规：确保人物着装得体、镜头角度端正，无低俗擦边与夸张猎奇引导。
                        """,
                List.of(
                        varSpec("raw_prompt", "待改写的原始视频提示词", true),
                        varSpec("dialogue", "可选镜头台词", false)
                ),
                "适配微信视频号相对稳健克制的审核标准，规避惊悚特写与极端情绪煽动"
        ));

        register(map, new BuiltinTemplate(
                "scribe.video.policy.overseas",
                "出海短剧过审策略（TikTok / ReelShort）",
                "user",
                """
                        请将下方原始视频提示词按「出海短剧过审策略（TikTok / ReelShort PG-13 尺度）」进行合规改写：
                        原始视频提示词：{{raw_prompt}}
                        关联台词（可选）：{{dialogue}}

                        【改写规则】
                        1. PG-13 动作与情感尺度：打斗与冲突保持电影级戏剧张力，但避免真实感血腥创伤、枪械直指镜头特写与露骨亲密画面。
                        2. 版权与肖像规避：严禁提及好莱坞明星、知名 IP 角色名或受版权保护的品牌标志。
                        3. 跨文化敏感规避：避免宗教符号冒犯、种族刻板印象、未成年人涉险及任何仇恨暗示表达。
                        4. 输出建议：保持简洁清晰的电影英文/中英双语动作描述，确保无画面文字与平台水印。
                        """,
                List.of(
                        varSpec("raw_prompt", "待改写的原始视频提示词", true),
                        varSpec("dialogue", "可选镜头台词", false)
                ),
                "适配 TikTok / ReelShort 等海外短剧渠道的 PG-13 尺度与跨文化合规策略"
        ));

        register(map, new BuiltinTemplate(
                "scribe.video.policy.google_veo",
                "谷歌 Veo / Gemini 视频防拒审策略",
                "user",
                """
                        请将下方原始视频提示词按「Google Veo / Gemini 视频生成严格防拒审策略」进行合规改写，最大程度避免触发 Google Safety Filter 误杀，同时保留电影级戏剧张力：
                        原始视频提示词：{{raw_prompt}}
                        关联台词（可选）：{{dialogue}}

                        【Google Veo 专项避坑规则】
                        1. 严格明确成年人设（防未成年人误杀）：严禁出现少女、少年、小孩、儿童、学生、校园、baby face、young girl/boy 等词；所有出场角色必须明确写为成年人（如 adult woman in her mid-20s、adult man in his late 20s）。
                        2. 禁用高敏暴力与颜色双关词：严禁出现 blood / bleeding / bloody / stab / kill / murder / corpse / gun / shoot / choke / wound / suicide / torture / execute / explode；连「血红（blood red）」也要改为「深红/绯红（crimson / deep scarlet）」，「拍摄（shoot）」改为「film / capture」，打斗冲突改为「tense cinematic standoff、sweeping robe、dramatic glint of light、shattering teacup、wide-eyed reaction」。
                        3. 零真人肖像与零版权 IP：严禁提及真实明星、公众人物、政治人物姓名或“长得像某人”，严禁出现受版权保护的角色、商标或真实警徽军徽；全部改用原创外貌与服饰材质描述。
                        4. 克制情感与着装安全：严禁出现 naked / nude / sexy / lingerie / seductive / undress / cleavage / passionate kiss 等擦边词；情感戏统一改为「warm eye contact、gentle hand touch、modest cinematic wardrobe、soft backlit silhouette」。
                        5. 规避违禁品与敏感符号：严禁出现针管/药片/毒品暗示、自伤、纵火、宗教/种族/政治敏感标识。
                        6. 输出格式：优先输出精准安全的英文 Veo 提示词（减少中译英意外引入触发词），并附中文对照说明；末尾保持干净电影质感，无画面文字与水印。
                        """,
                List.of(
                        varSpec("raw_prompt", "待改写的原始视频提示词", true),
                        varSpec("dialogue", "可选镜头台词，用于联合排查 Google 审核高敏词", false)
                ),
                "专为 Google Veo / Gemini 网页版视频生成设计的防 Safety Filter 拦截改写策略，重点防未成年人误杀、双关触发词与肖像版权拦截"
        ));

        return Collections.unmodifiableMap(map);
    }

    /**
     * 注册单条内置模板
     *
     * @param map      目标映射
     * @param template 模板记录
     */
    private static void register(Map<String, BuiltinTemplate> map, BuiltinTemplate template) {
        map.put(template.promptCode(), template);
    }

    /**
     * 构造变量声明元数据 Map（与 {@code ai_prompt.variables} 后台编辑器格式一致）
     *
     * @param name        变量名
     * @param description 中文说明
     * @param required    是否必填
     * @return 变量声明 Map
     */
    private static Map<String, Object> varSpec(String name, String description, boolean required) {
        Map<String, Object> spec = new LinkedHashMap<>();
        spec.put("name", name);
        spec.put("type", "string");
        spec.put("required", required);
        spec.put("description", description);
        return spec;
    }

    /**
     * 内置默认提示词模板记录
     *
     * @param promptCode 提示词编码
     * @param name       模板名称
     * @param role       消息角色
     * @param content    正文模板
     * @param variables  变量声明列表
     * @param remark     备注说明
     * @date: 2026-12-26 19:16:00
     * @author xiangqian
     */
    private record BuiltinTemplate(
            /**
             * 提示词编码
             */
            String promptCode,
            /**
             * 模板名称
             */
            String name,
            /**
             * 消息角色
             */
            String role,
            /**
             * 正文模板
             */
            String content,
            /**
             * 变量声明列表
             */
            List<Map<String, Object>> variables,
            /**
             * 备注说明
             */
            String remark
    ) {
    }
}
