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
),
(
  'scribe.storyboard.split',
  '短剧分镜拆镜导演模板',
  'user',
  '你是资深竖屏微短剧执行导演。请基于以下信息将目标章节拆解为高留存短剧分镜清单：\n- 作品与目标集：workId={{work_id}}，episodeId={{episode_id}}（目标画幅 {{aspect_ratio}}，目标集长 {{target_duration_sec}} 秒）\n- 原文与背景要求：{{chapter_focus}}\n\n【执行步骤】\n1. 先调用 get_work_bible、get_episode_pack 与 list_casting_groups 获取画风圣经、已定妆角色/场景与章节原文。\n2. 严格遵守短剧节奏法则：S01 前 3 秒黄金钩子、避免连续 3 镜低张力、中段有明确冲突升级或反转、末镜集尾卡点、按角色音色语速控制单镜台词字数。\n3. 每个镜头显式绑定出场角色与场景定妆组，并填写可直接出图的 visualAction 与 videoPrompt。\n4. 若本集已有旧镜头，先评估合并再带 overwrite=true 调用 save_episode_shots 落库。',
  '[{"name":"work_id","type":"string","required":true,"description":"作品ID"},{"name":"episode_id","type":"string","required":false,"description":"分镜集ID"},{"name":"aspect_ratio","type":"string","required":false,"description":"目标画幅（默认 9:16）"},{"name":"target_duration_sec","type":"string","required":false,"description":"目标单集时长秒数（默认 75）"},{"name":"chapter_focus","type":"string","required":false,"description":"指定改编章节标题、核心爽点或特殊要求"}]',
  '供 Claude / Cursor / Codex 通过 MCP 原生 Prompt 快捷呼出短剧分镜拆镜工作流'
),
(
  'scribe.review.consistency',
  '一致性防吃书与多模态审图评审模板',
  'user',
  '你是 Nebula Scribe 总编审与视觉监制。请对作品 workId={{work_id}}（重点范围：{{review_scope}}）执行「防吃书 + 多模态亲眼审图」双维度评审：\n\n【一、文本与设定防吃书核查】\n1. 调用 get_work_bible 与 get_writing_context 读取 L0 文风圣经、L1 章节滚动摘要、L2 未回收伏笔与角色状态。\n2. 按需调用 search_work_memory 检索关键道具、伤势、时间线与人物立场，列出潜在吃书/OOC/时间线矛盾及修复建议。\n\n【二、多模态亲眼审图与主图选定（可选）】\n3. 评审定妆照：调用 list_casting_groups(workId, includePreview=true) 检查五官一致性与服饰质感，对最佳版本调用 set_casting_primary_image 设为主图。\n4. 评审分镜多版 Take：调用 get_episode_pack(workId, episodeId, shotId, includePreview=true, allTakes=true) 对比构图与手部细节，直接调用 select_shot_take 选定最佳版本入片。\n5. 评审补充要求：{{extra_criteria}}',
  '[{"name":"work_id","type":"string","required":true,"description":"作品ID"},{"name":"review_scope","type":"string","required":true,"description":"评审范围（如 第1-5章 / 第1集 S01-S06 / 全部角色定妆）"},{"name":"extra_criteria","type":"string","required":false,"description":"额外重点关注项（如 手部细节、服化道连贯性、伏笔回收）"}]',
  '供 Claude / Cursor / Codex 呼出一致性防吃书核查与多模态审图选主图闭环'
),
(
  'scribe.video.i2v.cinematic',
  '电影感图生视频动静分离运镜模板',
  'user',
  '严格基于首帧画面自然延续运动，不重复改写人物外貌与背景陈设，单镜时长 {{duration_sec}} 秒。\n主体单一核心动作：{{subject_motion}}\n次级物理微动态反馈：{{physics_detail}}\n单一明确运镜：{{camera_motion}}\n节奏与稳定护栏：{{pacing_tone}}，保持人物五官、手部五指结构、服装材质与建筑透视全程稳定，无面部融化、无闪烁、无多余文字与突兀剪辑。',
  '[{"name":"duration_sec","type":"string","required":true,"description":"目标视频时长（秒，建议 4~5）"},{"name":"subject_motion","type":"string","required":true,"description":"主体 1 个具体可观测物理动作"},{"name":"physics_detail","type":"string","required":false,"description":"发丝/雨滴/衣摆/光影等自然物理微动态"},{"name":"camera_motion","type":"string","required":true,"description":"单一明确运镜（缓推/固定/缓拉/跟拍）"},{"name":"pacing_tone","type":"string","required":false,"description":"动作速度与电影质感基调"}]',
  '遵循「动静分离」铁律的通用图生视频（Kling / Seedance / Gemini Omni）提示词模板'
),
(
  'scribe.video.i2v.dialogue',
  '短剧实拍对口型稳态表演视频模板',
  'user',
  '严格基于首帧近景/特写稳态延续，单镜时长 {{duration_sec}} 秒，人物自然说出台词并保持情绪克制真实。\n说话情绪与微表情变化：{{expression_shift}}\n口型与头部细微姿态：自然清晰的说话口型节奏，伴随轻微眨眼、眼神聚焦与小幅呼吸起伏（头部转角控制在 15 度以内，避免大转身或剧烈手部动作）。\n环境微动态：{{ambient_motion}}\n镜头稳定约束：{{camera_motion}}（优先固定机位或极缓推镜），高度锁死人物五官与参考首帧一致，无嘴部畸变、无面部融化、无字幕水印。',
  '[{"name":"duration_sec","type":"string","required":true,"description":"镜头时长（秒，须满足台词字数 <= 时长*语速*0.9）"},{"name":"expression_shift","type":"string","required":true,"description":"说话过程中的细微神态与眼神变化"},{"name":"ambient_motion","type":"string","required":false,"description":"背景微光、发丝轻动或前景虚化微动态"},{"name":"camera_motion","type":"string","required":true,"description":"安全运镜（固定三脚架机位 / 极缓平滑推镜）"}]',
  '专为实拍对口型（lipsync）镜头设计的防崩脸稳态图生视频模板'
),
(
  'scribe.video.i2v.transition',
  '首尾帧接力与大幅度动作过渡视频模板',
  'user',
  '以给定首帧为起点、目标尾帧为终点，在 {{duration_sec}} 秒内完成自然连贯的物理过渡运动。\n主体位移或道具变化轨迹：{{transition_path}}\n运镜衔接方式：{{camera_bridge}}\n物理连贯与光影过渡：{{lighting_continuity}}\n防穿帮约束：人物比例、服装褶皱与核心道具结构全程连贯平滑演进，严禁中途瞬移、物体凭空消失、多肢体或画面融化变形。',
  '[{"name":"duration_sec","type":"string","required":true,"description":"过渡时长（秒，建议 5）"},{"name":"transition_path","type":"string","required":true,"description":"从首帧到尾帧的主体走位、视线或道具动作路径"},{"name":"camera_bridge","type":"string","required":true,"description":"首尾帧之间的平滑运镜轨迹"},{"name":"lighting_continuity","type":"string","required":false,"description":"光影色温与景深过渡细节"}]',
  '供 carry_tail 首尾帧接力或大幅度走位/道具切换镜头使用，降低视频幻觉'
),
(
  'scribe.video.policy.general',
  '视频生成通用防拒审策略',
  'user',
  '请将下方原始视频提示词按「视频模型通用防拒审策略（适用于 Veo / 可灵 / Seedance 等）」进行合规改写，确保既保留电影张力又不触发安全拦截：\n原始视频提示词：{{raw_prompt}}\n关联台词（可选）：{{dialogue}}\n\n【改写规则】\n1. 暴力血腥借位：严禁出现鲜血喷溅、刀剑入体、割喉、血肉模糊、尸体特写、窒息掐脖等直白描述；改用电影化借位手法（寒光一闪、衣摆飘落、人物骤缩瞳孔特写、剪影后退、器物落地碎裂）。\n2. 危险动作与自残规避：严禁描绘自伤、跳楼、纵火细节或危险化学品操作；改用远景剪影、象征性空镜或动作结果留白。\n3. 人物与版权安全：严禁出现真实明星姓名、真实政治人物、未成年人受伤害画面或敏感服装暴露描述。\n4. 负向安全护栏：在输出末尾保留「画面克制电影质感，无血腥、无暴力特写、无低俗暴露、无水印文字」。',
  '[{"name":"raw_prompt","type":"string","required":true,"description":"待合规改写的原始视频提示词"},{"name":"dialogue","type":"string","required":false,"description":"可选镜头台词，用于联合排查语义风险"}]',
  '视频模型通用防拒审策略（Veo / Kling / Seedance），用影视借位手法替代高危画面描述'
),
(
  'scribe.video.policy.douyin',
  '抖音 / 红果短剧过审策略',
  'user',
  '请将下方原始视频提示词按「抖音 / 红果竖屏短剧平台过审策略」进行合规优化：\n原始视频提示词：{{raw_prompt}}\n关联台词（可选）：{{dialogue}}\n\n【改写规则】\n1. 强爽点不过线：保留短剧高冲突与反转张力，但所有肢体冲突须转为克制推搡、兵器格挡、气场对峙或眼神压迫，禁止殴打流血、极端霸凌与以暴制暴特写。\n2. 服化道与低俗红线：避免衣衫不整、过度暴露、亲密床戏或性暗示动作；情感戏优先用眼神拉丝、手部轻触、逆光剪影表达。\n3. 价值观与敏感元素：避免宣扬极端拜金、歧视、迷信封建仪式特写或抹黑公职/医护/军警职业形象。\n4. 字幕与台词清洁：对高危台词词眼做合理化柔化，画面保持干净无违规文字与医疗/金融诱导信息。',
  '[{"name":"raw_prompt","type":"string","required":true,"description":"待优化的原始视频提示词"},{"name":"dialogue","type":"string","required":false,"description":"可选镜头台词"}]',
  '适配抖音短剧与红果短剧的审核红线，在保留强冲突爽点的同时降低平台驳回率'
),
(
  'scribe.video.policy.wechat',
  '微信视频号过审策略',
  'user',
  '请将下方原始视频提示词按「微信视频号稳健过审策略」进行合规改写：\n原始视频提示词：{{raw_prompt}}\n关联台词（可选）：{{dialogue}}\n\n【改写规则】\n1. 情绪与节奏更克制：减少歇斯底里嘶吼、恶意羞辱、家庭极端对立与惊悚吓人跳脸特写，改用冷峻克制的表演和细腻微表情推进冲突。\n2. 惊悚恐怖降级：避免鬼魅特写、阴森灵异仪式、血色光影与令人不适的畸形画面；悬疑氛围改用冷暖光影对比、雨夜窗影、空镜悬念营造。\n3. 画面端庄合规：确保人物着装得体、镜头角度端正，无低俗擦边与夸张猎奇引导。',
  '[{"name":"raw_prompt","type":"string","required":true,"description":"待改写的原始视频提示词"},{"name":"dialogue","type":"string","required":false,"description":"可选镜头台词"}]',
  '适配微信视频号相对稳健克制的审核标准，规避惊悚特写与极端情绪煽动'
),
(
  'scribe.video.policy.overseas',
  '出海短剧过审策略（TikTok / ReelShort）',
  'user',
  '请将下方原始视频提示词按「出海短剧过审策略（TikTok / ReelShort PG-13 尺度）」进行合规改写：\n原始视频提示词：{{raw_prompt}}\n关联台词（可选）：{{dialogue}}\n\n【改写规则】\n1. PG-13 动作与情感尺度：打斗与冲突保持电影级戏剧张力，但避免真实感血腥创伤、枪械直指镜头特写与露骨亲密画面。\n2. 版权与肖像规避：严禁提及好莱坞明星、知名 IP 角色名或受版权保护的品牌标志。\n3. 跨文化敏感规避：避免宗教符号冒犯、种族刻板印象、未成年人涉险及任何仇恨暗示表达。\n4. 输出建议：保持简洁清晰的电影英文/中英双语动作描述，确保无画面文字与平台水印。',
  '[{"name":"raw_prompt","type":"string","required":true,"description":"待改写的原始视频提示词"},{"name":"dialogue","type":"string","required":false,"description":"可选镜头台词"}]',
  '适配 TikTok / ReelShort 等海外短剧渠道的 PG-13 尺度与跨文化合规策略'
),
(
  'scribe.video.policy.google_veo',
  '谷歌 Veo / Gemini 视频防拒审策略',
  'user',
  '请将下方原始视频提示词按「Google Veo / Gemini 视频生成严格防拒审策略」进行合规改写，最大程度避免触发 Google Safety Filter 误杀，同时保留电影级戏剧张力：\n原始视频提示词：{{raw_prompt}}\n关联台词（可选）：{{dialogue}}\n\n【Google Veo 专项避坑规则】\n1. 严格明确成年人设（防未成年人误杀）：严禁出现少女、少年、小孩、儿童、学生、校园、baby face、young girl/boy 等词；所有出场角色必须明确写为成年人（如 adult woman in her mid-20s、adult man in his late 20s）。\n2. 禁用高敏暴力与颜色双关词：严禁出现 blood / bleeding / bloody / stab / kill / murder / corpse / gun / shoot / choke / wound / suicide / torture / execute / explode；连「血红（blood red）」也要改为「深红/绯红（crimson / deep scarlet）」，「拍摄（shoot）」改为「film / capture」，打斗冲突改为「tense cinematic standoff、sweeping robe、dramatic glint of light、shattering teacup、wide-eyed reaction」。\n3. 零真人肖像与零版权 IP：严禁提及真实明星、公众人物、政治人物姓名或“长得像某人”，严禁出现受版权保护的角色、商标或真实警徽军徽；全部改用原创外貌与服饰材质描述。\n4. 克制情感与着装安全：严禁出现 naked / nude / sexy / lingerie / seductive / undress / cleavage / passionate kiss 等擦边词；情感戏统一改为「warm eye contact、gentle hand touch、modest cinematic wardrobe、soft backlit silhouette」。\n5. 规避违禁品与敏感符号：严禁出现针管/药片/毒品暗示、自伤、纵火、宗教/种族/政治敏感标识。\n6. 输出格式：优先输出精准安全的英文 Veo 提示词（减少中译英意外引入触发词），并附中文对照说明；末尾保持干净电影质感，无画面文字与水印。',
  '[{"name":"raw_prompt","type":"string","required":true,"description":"待改写的原始视频提示词"},{"name":"dialogue","type":"string","required":false,"description":"可选镜头台词，用于联合排查 Google 审核高敏词"}]',
  '专为 Google Veo / Gemini 网页版视频生成设计的防 Safety Filter 拦截改写策略，重点防未成年人误杀、双关触发词与肖像版权拦截'
);
