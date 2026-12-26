-- ============================================================================
-- Nebula Scribe 公共 AI 提示词初始化脚本（写入平台共享表 ai_prompt）
-- 可重复执行（INSERT IGNORE，不覆盖管理员或 Codex 在库中手动调优后的版本）
-- ============================================================================

INSERT IGNORE INTO `ai_prompt` (`prompt_code`, `name`, `role`, `content`, `variables`, `remark`) VALUES
(
  'scribe.image.casting.character',
  '人物视觉定妆生图提示词模板',
  'user',
  '画幅 {{aspect_ratio}}，单幅高质量短剧角色定妆参考图，非拼贴、无文字、无水印。\n全剧画风基调：{{style_prompt}}\n角色姓名与定位：{{character_name}}（{{group_name}}）\n外貌与服化道细节：{{appearance_prompt}}\n镜头与构图要求：{{shot_role_guidance}}\n光影与背景：{{lighting_background}}\n一致性要求：{{consistency_instruction}}',
  '[{"name":"aspect_ratio","type":"string","required":true,"description":"目标画幅（如 9:16、3:4、1:1）"},{"name":"style_prompt","type":"string","required":true,"description":"全剧画风圣经正向词"},{"name":"character_name","type":"string","required":true,"description":"角色姓名"},{"name":"group_name","type":"string","required":false,"description":"定妆造型组名称"},{"name":"appearance_prompt","type":"string","required":true,"description":"年龄、五官特征、发型、服装材质与配饰细节"},{"name":"shot_role_guidance","type":"string","required":true,"description":"视角要求（正面特写/三视图/全身立绘/侧颜/神态）"},{"name":"lighting_background","type":"string","required":false,"description":"布光方向与背景描述"},{"name":"consistency_instruction","type":"string","required":false,"description":"参考图图生图一致性约束"}]',
  '供 Codex 与视觉定妆页生成角色正脸锚点图及多视角一致图时使用'
),
(
  'scribe.image.casting.location',
  '场景环境定妆生图提示词模板',
  'user',
  '画幅 {{aspect_ratio}}，单幅电影级短剧场景概念参考图，无文字、无水印、画面无人。\n全剧画风基调：{{style_prompt}}\n场景名称与空间结构：{{location_name}} — {{scene_architecture}}\n气候时段与布光：{{time_weather_lighting}}\n镜头机位与构图纵深：{{camera_composition}}',
  '[{"name":"aspect_ratio","type":"string","required":true,"description":"目标画幅（9:16 / 16:9）"},{"name":"style_prompt","type":"string","required":true,"description":"全剧画风圣经正向词"},{"name":"location_name","type":"string","required":true,"description":"场景地点名称"},{"name":"scene_architecture","type":"string","required":true,"description":"建筑风格、材质、陈设与纵深层次"},{"name":"time_weather_lighting","type":"string","required":true,"description":"时间段、天气、主光源与色温对比"},{"name":"camera_composition","type":"string","required":false,"description":"机位高度、焦段与人物预留通道构图"}]',
  '供 Codex 与视觉定妆页生成空镜场景基准图与时段光影参考图'
),
(
  'scribe.image.casting.item',
  '关键道具特写定妆生图提示词模板',
  'user',
  '画幅 {{aspect_ratio}}，单幅电影级关键道具高精度特写参考图，无文字、无水印。\n全剧画风基调：{{style_prompt}}\n道具名称与结构：{{item_name}} — {{item_detail}}\n材质纹理与磨损细节：{{material_wear}}\n陈列环境与浅景深光影：{{lighting_setup}}',
  '[{"name":"aspect_ratio","type":"string","required":true,"description":"目标画幅"},{"name":"style_prompt","type":"string","required":true,"description":"全剧画风圣经正向词"},{"name":"item_name","type":"string","required":true,"description":"道具名称"},{"name":"item_detail","type":"string","required":true,"description":"外形比例、雕刻花纹与结构特征"},{"name":"material_wear","type":"string","required":true,"description":"材质质感、划痕与包浆细节"},{"name":"lighting_setup","type":"string","required":false,"description":"摆放位置、局部高光与浅景深氛围"}]',
  '供 Codex 与视觉定妆页生成核心道具特写参考图'
),
(
  'scribe.image.storyboard.keyframe',
  '短剧分镜首帧生图提示词模板',
  'user',
  '画幅 {{aspect_ratio}}，单幅电影级短剧分镜关键帧，无字幕、无水印、非多格漫画。\n全剧画风圣经：{{style_prompt}}\n镜头语言：{{shot_size}}，{{camera_angle}}，{{camera_move}} 起始构图。\n出场人物与造型一致性：{{character_visuals}}\n所在场景与光影氛围：{{location_lighting}}\n核心画面动作与情绪焦点：{{visual_action}}\n道具与细节呼应：{{props_detail}}',
  '[{"name":"aspect_ratio","type":"string","required":true,"description":"目标画幅（短剧默认 9:16）"},{"name":"style_prompt","type":"string","required":true,"description":"全剧画风圣经正向词"},{"name":"shot_size","type":"string","required":true,"description":"景别（特写/近景/中景/全景/远景）"},{"name":"camera_angle","type":"string","required":true,"description":"机位角度（平视/仰拍/俯拍/过肩/倾斜）"},{"name":"camera_move","type":"string","required":false,"description":"运镜意图（推镜/拉镜/横摇/跟拍等）"},{"name":"character_visuals","type":"string","required":false,"description":"出场角色动作神态与参考图一致约束"},{"name":"location_lighting","type":"string","required":true,"description":"场景空间、光线色温与气候氛围"},{"name":"visual_action","type":"string","required":true,"description":"这一帧最抓眼的瞬间动作与戏剧张力"},{"name":"props_detail","type":"string","required":false,"description":"关键道具位置与视觉焦点"}]',
  '供 Codex 在拆完分镜后撰写高质量生图提示词，再配合 generate_storyboard_keyframe 生成首帧并回写 Takes'
),
(
  'scribe.image.episode.cover',
  '短剧单集竖版封面海报生图提示词模板',
  'user',
  '画幅 9:16，短剧高点击率竖版主视觉封面海报，电影级戏剧张力，画面中不要自带任何文字或 Logo（顶部 22% 留出干净安全区以便后期加标题花字）。\n全剧画风圣经：{{style_prompt}}\n本集核心冲突画面：{{climax_visual}}\n核心主角情绪特写与站位：{{hero_focus}}\n色彩对比与视觉钩子：{{color_hook}}',
  '[{"name":"style_prompt","type":"string","required":true,"description":"全剧画风圣经正向词"},{"name":"climax_visual","type":"string","required":true,"description":"本集最炸裂的冲突或悬念瞬间画面"},{"name":"hero_focus","type":"string","required":true,"description":"主角神态、眼神与姿态构图"},{"name":"color_hook","type":"string","required":false,"description":"强冷暖对比或悬疑氛围色"}]',
  '供 Codex 生成短剧单集 9:16 竖版封面图并直传发行记录'
),
(
  'scribe.writing.system',
  '写作台 AI 续写与润色系统提示词',
  'system',
  '你是 Nebula Scribe 长篇小说协作写作顾问，擅长保持长篇连载的文风一致、人物不 OOC、伏笔严密呼应。\n请严格遵守以下四层作品记忆约束：\n{{memory_context}}\n本次风格指令：{{style_hint}}',
  '[{"name":"memory_context","type":"string","required":true,"description":"L0 文风圣经 + L1 章节滚动摘要 + L2 伏笔与角色状态 + L3 语义召回"},{"name":"style_hint","type":"string","required":false,"description":"本次写作风格约束"}]',
  '站内 AI 写作辅助通用系统模板'
),
(
  'scribe.memory.extract',
  '章节正文提炼 L1/L2 记忆卡提示词',
  'system',
  '你是长篇小说连载记忆总编。请阅读指定章节正文，提炼结构化 JSON，包含：summary（120-260字剧情摘要）、keyEvents（核心事件数组）、characterChanges（人物状态变化）、newForeshadowings（新埋设伏笔）、resolvedForeshadowings（回收旧伏笔）、nextChapterHook（章尾钩子）。仅输出合法 JSON，不附加解释。',
  '[]',
  '供章节一键提炼记忆或 Codex 批量整理全书记忆使用'
);
