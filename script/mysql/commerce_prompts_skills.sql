-- ============================================================================
-- Nebula Commerce 电商带货初始化数据：
-- 1. 4 套爆款带货剧本公式模板（ecom_formula_template）
-- 2. 基础广告法违禁词与平台合规规则（ecom_compliance_rule）
-- 3. 8 套电商核心提示词模板（ai_prompt + ecom_prompt_meta）
-- 4. 5 套电商工业化制片技能（ai_skill）
-- 全部采用 INSERT IGNORE，可安全重复执行
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. 4 套内置爆款带货剧本公式（ecom_formula_template）
-- ----------------------------------------------------------------------------
INSERT IGNORE INTO `ecom_formula_template` (`code`, `name`, `category`, `style`, `target_duration_sec`, `aspect_ratio`, `description`, `slots_json`, `source_type`) VALUES
(
  'FORMULA_PAS_SEEDING',
  'PAS 痛点种草型（高通用转化）',
  'general',
  'ecom_ugc',
  28,
  '9:16',
  '适合护肤、个护、家居日用、小家电等强痛点品类。前 3 秒痛点可视化抓停，中段商品救场+微距实测，末尾清晰利益点引导下单。',
  '[{"seqNo":1,"shotRole":"hook","title":"3秒痛点抓停","durationSec":3.0,"shotSize":"closeup","cameraAngle":"eye","cameraMove":"push_in","needProduct":false,"needTalent":true,"guidance":"直击目标人群最扎心的真实使用痛点画面，禁止平淡开场"},{"seqNo":2,"shotRole":"pain","title":"痛点放大共鸣","durationSec":3.5,"shotSize":"medium_close","cameraAngle":"eye","cameraMove":"static","needProduct":false,"needTalent":true,"guidance":"展示传统方案的糟糕体验或尴尬瞬间，强化代入感"},{"seqNo":3,"shotRole":"reveal","title":"商品救场亮相","durationSec":4.0,"shotSize":"medium_close","cameraAngle":"eye","cameraMove":"push_in","needProduct":true,"needTalent":true,"guidance":"主角商品正面高清亮相，锁死外形与包装文字，光影通透"},{"seqNo":4,"shotRole":"selling_point","title":"核心卖点微距","durationSec":4.5,"shotSize":"extreme_closeup","cameraAngle":"macro","cameraMove":"orbit_arc","needProduct":true,"needTalent":false,"guidance":"展示材质、质地、滴落、结构或核心工艺细节"},{"seqNo":5,"shotRole":"proof","title":"使用实测对比","durationSec":4.5,"shotSize":"closeup","cameraAngle":"eye","cameraMove":"static","needProduct":true,"needTalent":true,"guidance":"真实上手/上身/使用后的客观状态变化对比"},{"seqNo":6,"shotRole":"lifestyle","title":"生活场景代入","durationSec":4.5,"shotSize":"medium","cameraAngle":"eye","cameraMove":"pull_out","needProduct":true,"needTalent":true,"guidance":"展示拥有后的愉悦状态与高频使用场景"},{"seqNo":7,"shotRole":"cta","title":"利益点与小黄车CTA","durationSec":4.0,"shotSize":"medium_close","cameraAngle":"eye","cameraMove":"static","needProduct":true,"needTalent":true,"guidance":"达人手持商品稳态口播限时机制与赠品，底部22%留安全区"}]',
  'builtin'
),
(
  'FORMULA_UGC_TALKING',
  'UGC 素人口播实测型（高信任感）',
  'general',
  'ecom_ugc',
  24,
  '9:16',
  '适合信息流测流、高客单决策品与强信任背书类目。真实自然窗光 + 手持实测，降低广告抵触感。',
  '[{"seqNo":1,"shotRole":"hook","title":"手持反差提问","durationSec":3.0,"shotSize":"medium_close","cameraAngle":"eye","cameraMove":"static","needProduct":true,"needTalent":true,"guidance":"达人手持商品直面镜头抛出反常识或强共鸣问题"},{"seqNo":2,"shotRole":"proof","title":"开盖/现场实测","durationSec":4.5,"shotSize":"closeup","cameraAngle":"overhead","cameraMove":"static","needProduct":true,"needTalent":true,"guidance":"第一视角或俯拍演示真实质地、操作便捷度"},{"seqNo":3,"shotRole":"selling_point","title":"细节卖点特写","durationSec":4.0,"shotSize":"extreme_closeup","cameraAngle":"macro","cameraMove":"push_in","needProduct":true,"needTalent":false,"guidance":"聚焦成分/接口/面料纹理等差异化细节"},{"seqNo":4,"shotRole":"pain","title":"达人证言排雷","durationSec":4.5,"shotSize":"medium_close","cameraAngle":"eye","cameraMove":"static","needProduct":true,"needTalent":true,"guidance":"口播打消核心顾虑，手持保持稳态不乱晃"},{"seqNo":5,"shotRole":"lifestyle","title":"真实日常搭配","durationSec":4.0,"shotSize":"medium","cameraAngle":"eye","cameraMove":"pull_out","needProduct":true,"needTalent":true,"guidance":"展示居家/通勤/随身携带的真实使用氛围"},{"seqNo":6,"shotRole":"cta","title":"囤货理由与CTA","durationSec":4.0,"shotSize":"medium_close","cameraAngle":"eye","cameraMove":"static","needProduct":true,"needTalent":true,"guidance":"明确价格锚点与赠品，引导点击左下角"}]',
  'builtin'
),
(
  'FORMULA_UNBOXING_MACRO',
  '3 秒解压开箱炫技型（强视觉留存）',
  'digital_3c',
  'ecom_unboxing',
  22,
  '9:16',
  '适合 3C 数码、美妆礼盒、零食饮品与高颜值新品。开篇极致解压动作抓停，全程高质感棚拍与微距运镜。',
  '[{"seqNo":1,"shotRole":"hook","title":"3秒极致解压开箱","durationSec":3.0,"shotSize":"closeup","cameraAngle":"overhead","cameraMove":"push_in","needProduct":true,"needTalent":false,"guidance":"撕膜/磁吸开盒/倒出瞬间的强视觉抓停特写"},{"seqNo":2,"shotRole":"reveal","title":"主体高光亮相","durationSec":3.5,"shotSize":"closeup","cameraAngle":"low","cameraMove":"orbit_arc","needProduct":true,"needTalent":false,"guidance":"15度以内缓弧线环绕，凸显金属/玻璃/磨砂质感"},{"seqNo":3,"shotRole":"selling_point","title":"核心工艺微距","durationSec":4.0,"shotSize":"extreme_closeup","cameraAngle":"macro","cameraMove":"push_in","needProduct":true,"needTalent":false,"guidance":"材质高光、水珠/热气/按键反馈等微动态展示"},{"seqNo":4,"shotRole":"proof","title":"上手功能演示","durationSec":4.0,"shotSize":"medium_close","cameraAngle":"eye","cameraMove":"static","needProduct":true,"needTalent":true,"guidance":"单动作演示最直观的核心功能，手部五指稳妥自然"},{"seqNo":5,"shotRole":"lifestyle","title":"全家福/桌面陈列","durationSec":3.5,"shotSize":"medium","cameraAngle":"high","cameraMove":"pull_out","needProduct":true,"needTalent":false,"guidance":"展示完整配件/礼盒价值感"},{"seqNo":6,"shotRole":"cta","title":"英雄定格与利益点","durationSec":4.0,"shotSize":"closeup","cameraAngle":"eye","cameraMove":"static","needProduct":true,"needTalent":false,"guidance":"商品居中略偏上定格，顶部25%与底部22%留干净安全区"}]',
  'builtin'
),
(
  'FORMULA_TVC_PREMIUM',
  'TVC 高质感商业大片（品牌溢价型）',
  'beauty',
  'ecom_tvc',
  18,
  '9:16',
  '适合香水、美妆主推品、服饰穿搭与品牌新品首发。电影级布光与慢动作质感，主打高级审美与品牌心智。',
  '[{"seqNo":1,"shotRole":"hook","title":"氛围光影意境开篇","durationSec":3.0,"shotSize":"closeup","cameraAngle":"eye","cameraMove":"push_in","needProduct":true,"needTalent":false,"guidance":"光影穿透镜面/水波/织物，引出商品轮廓悬念"},{"seqNo":2,"shotRole":"selling_point","title":"材质微观动态","durationSec":3.5,"shotSize":"extreme_closeup","cameraAngle":"macro","cameraMove":"static","needProduct":true,"needTalent":false,"guidance":"精华滴落/丝绸飘动/水雾弥散等高质感物理微动态"},{"seqNo":3,"shotRole":"lifestyle","title":"模特高级感展示","durationSec":4.0,"shotSize":"medium_close","cameraAngle":"eye","cameraMove":"pull_out","needProduct":true,"needTalent":true,"guidance":"克制慢动作展示上身或持握姿态，高定杂志光影"},{"seqNo":4,"shotRole":"reveal","title":"商品英雄镜头缓推","durationSec":4.0,"shotSize":"closeup","cameraAngle":"low","cameraMove":"push_in","needProduct":true,"needTalent":false,"guidance":"商品正面主视觉居中偏上，锁死 Logo 与瓶身比例"},{"seqNo":5,"shotRole":"cta","title":"品牌定格留白","durationSec":3.5,"shotSize":"medium","cameraAngle":"eye","cameraMove":"static","needProduct":true,"needTalent":false,"guidance":"极简高级定格画面，为品牌 Slogan 与活动贴片留出纯净区域"}]',
  'builtin'
);

-- ----------------------------------------------------------------------------
-- 2. 基础广告法违禁词与平台合规规则（ecom_compliance_rule）
-- ----------------------------------------------------------------------------
INSERT IGNORE INTO `ecom_compliance_rule` (`platform`, `category`, `rule_type`, `pattern`, `severity`, `reason`, `safe_alternative`) VALUES
('all', 'general', 'forbidden_word', '第一', 'block', '广告法禁止使用绝对化排名用语', '口碑热销 / 备受欢迎 / 进阶之选'),
('all', 'general', 'forbidden_word', '最好', 'block', '广告法禁止使用最高级绝对化用语', '体验出色 / 备受好评 / 质感出众'),
('all', 'general', 'forbidden_word', '国家级', 'block', '广告法禁止使用国家级等权威背书违规词', '严选品质 / 匠心工艺'),
('all', 'general', 'forbidden_word', '全网最低', 'block', '涉嫌虚假价格承诺与绝对化用语', '限时福利价 / 专属宠粉机制'),
('all', 'general', 'forbidden_word', '100%有效', 'block', '禁止对效果作绝对化保证', '口碑实测好评 / 多数用户反馈满意'),
('all', 'general', 'forbidden_word', '绝对', 'block', '绝对化用语易触发平台限流与判罚', '很值得尝试 / 表现相当稳定'),
('all', 'general', 'forbidden_word', '根治', 'block', '普通商品严禁使用医疗疗效词汇', '舒缓改善 / 日常温和呵护'),
('all', 'general', 'forbidden_word', '治疗', 'block', '非药品/医疗器械严禁宣称治疗功效', '日常护理 / 温和修护'),
('all', 'general', 'forbidden_word', '零副作用', 'block', '禁止绝对化安全承诺', '配方温和 / 敏感肌友好参考'),
('all', 'general', 'forbidden_word', '永久', 'warn', '绝对化时效承诺存在合规风险', '持久续航 / 长效陪伴'),
('all', 'beauty', 'risk_claim', '七天美白', 'block', '普通化妆品禁止夸大速效美白承诺', '坚持使用助力提亮匀净肤色'),
('all', 'beauty', 'risk_claim', '抗衰老', 'warn', '需具备对应功效评价依据，否则存在超范围宣称风险', '紧致淡纹 / 呵护年轻态肌肤'),
('all', 'food', 'risk_claim', '减肥', 'block', '普通食品严禁宣称减肥瘦身功效', '轻盈代餐 / 低卡无负担之选'),
('douyin', 'general', 'forbidden_word', '秒杀全网', 'block', '抖音电商禁止夸张引流与全网比价词', '直播间专属福利 / 限时加赠'),
('xiaohongshu', 'general', 'forbidden_word', '微信号', 'block', '小红书严禁正文/口播导流站外联系方式', '点击下方商品卡片了解详情');

-- ----------------------------------------------------------------------------
-- 3. 8 套电商核心提示词模板（写入 ai_prompt + ecom_prompt_meta）
-- ----------------------------------------------------------------------------
INSERT IGNORE INTO `ai_prompt` (`prompt_code`, `name`, `role`, `content`, `variables`, `remark`) VALUES
(
  'ecom.brief.extract',
  '电商商品卖点与合规 Brief 提炼模板',
  'system',
  '你是资深抖音/小红书电商策略总监。请根据用户提供的商品原始资料，提炼可直接用于短视频带货的结构化 JSON，字段包括：targetAudience（目标人群画像）、painPoints（3条高频真实痛点数组）、sellingPoints（3条核心卖点数组，每条含 title、proof、visualHint 可视化拍法）、priceOffer（利益点与促单机制）、specs（尺寸/材质/颜色等物理防变形参数）、complianceRisks（原文中可能违反广告法的风险词与合规替代建议）。仅输出合法 JSON。',
  '[]',
  '从商品详情页文案快速提炼标准化带货 Brief'
),
(
  'ecom.storyboard.split',
  '电商带货分镜拆镜导演模板',
  'user',
  '你是资深高转化电商短视频导演。请基于以下商品信息与爆款公式，拆解为 {{target_duration_sec}} 秒（画幅 {{aspect_ratio}}，投放平台 {{platform}}）的带货分镜脚本：\n- 商品名称与规格：{{product_name}}（{{product_specs}}）\n- 目标人群与痛点：{{target_audience}}｜{{pain_points}}\n- 核心卖点：{{selling_points}}\n- 促销利益点与 CTA：{{price_offer}}\n- 爆款公式骨架：{{formula_name}}\n\n【强制规则】\n1. 黄金 3 秒（S01）：必须用「痛点可视化 / 反差对比 / 解压微距」抓停，禁止平淡开场。\n2. 单镜单动作：每镜 2.5~5 秒，口播净字数 <= durationSec * speakingRate * 0.9（电商口播语速默认 5.0 字/秒）。\n3. 广告法合规：严禁极限词（最、第一、国家级、根治、100%有效、绝对、全网最低等），全部用场景体验与客观材质表达。\n4. 平台安全区：9:16 画面底部 22% 与右侧 15% 严禁摆放商品核心主体或关键信息。\n5. 输出结构化 JSON 分镜数组，每镜包含 seqNo、shotRole、durationSec、shotSize、cameraAngle、cameraMove、voiceoverText、onScreenText、visualAction、imagePrompt、videoPrompt。',
  '[{"name":"target_duration_sec","type":"string","required":true,"description":"目标成片时长（秒）"},{"name":"aspect_ratio","type":"string","required":true,"description":"目标画幅（默认 9:16）"},{"name":"platform","type":"string","required":true,"description":"投放平台（douyin/xiaohongshu/wechat_channels/tiktok）"},{"name":"product_name","type":"string","required":true,"description":"商品名称"},{"name":"product_specs","type":"string","required":false,"description":"物理规格（颜色/材质/尺寸）"},{"name":"target_audience","type":"string","required":true,"description":"目标人群"},{"name":"pain_points","type":"string","required":true,"description":"核心痛点"},{"name":"selling_points","type":"string","required":true,"description":"核心卖点"},{"name":"price_offer","type":"string","required":false,"description":"价格锚点与赠品机制"},{"name":"formula_name","type":"string","required":true,"description":"选用的爆款公式名称"}]',
  '电商带货核心拆镜导演模板'
),
(
  'ecom.compliance.check',
  '电商口播与花字广告法合规审校模板',
  'user',
  '你是熟悉中国《广告法》及 {{platform}} 平台审核规则的电商合规顾问。请逐条审校以下带货脚本（类目：{{category}}）：\n{{script_text}}\n\n请输出 JSON：{"passed":boolean,"issues":[{"shotSeq":number,"matchedText":string,"severity":"block|warn","reason":string,"safeRewrite":string}]}。要求改写后的话术既 100% 合规，又保留强种草转化张力。',
  '[{"name":"platform","type":"string","required":true,"description":"投放平台"},{"name":"category","type":"string","required":true,"description":"商品类目"},{"name":"script_text","type":"string","required":true,"description":"待审校分镜口播与花字内容"}]',
  '广告法与平台违禁词 AI 合规复审与改写模板'
),
(
  'ecom.image.product.studio',
  '商品锁形棚拍与场景融合生图模板',
  'user',
  '画幅 {{aspect_ratio}}，商业广告级产品摄影，单幅完整画面，无多余水印、无促销价格贴纸、非多格拼贴。\n品牌画风基调：{{style_prompt}}\n商品绝对锁形：严格保持参考图中「{{product_name}}」的外形比例、颜色、材质质感、瓶身/包装轮廓与原始 Logo 文字完全一致，禁止篡改或扭曲任何商品细节。\n场景陈设与道具：{{scene_setup}}（道具克制不抢主角商品焦点）\n布光与安全区：{{lighting_setup}}，主光勾勒商品轮廓高光，浅景深虚化背景，顶部 20% 与底部 22% 留出干净安全区。',
  '[{"name":"aspect_ratio","type":"string","required":true,"description":"目标画幅"},{"name":"style_prompt","type":"string","required":true,"description":"品牌视觉基调"},{"name":"product_name","type":"string","required":true,"description":"商品名称"},{"name":"scene_setup","type":"string","required":true,"description":"摆放环境与辅助道具"},{"name":"lighting_setup","type":"string","required":false,"description":"布光方向与景深氛围"}]',
  '基于真实商品实拍图进行高质量棚拍或生活场景融合'
),
(
  'ecom.image.ugc.keyframe',
  '达人手持带货 UGC 分镜首帧模板',
  'user',
  '画幅 {{aspect_ratio}}，真实感高端电商种草短视频首帧，单幅画面、无字幕、无水印。\n视觉基调：{{style_prompt}}\n镜头与安全区：{{shot_size}}，{{camera_angle}}，主体居中略偏上（严格避开底部 22% 购物车区与右侧 15% 互动按钮区）。\n达人形象与手部动作：{{talent_visuals}}，自然真实微表情，手部稳妥握持/展示商品，严格五指解剖结构自然、手指与商品表面接触贴合无穿模。\n商品绝对保真：严格还原参考图中「{{product_name}}」的尺寸比例、颜色与包装印刷细节，正面清晰朝向镜头。\n环境与光线：{{location_lighting}}（真实室内自然窗光或柔光补光，自然皮肤纹理不塑料磨皮）。',
  '[{"name":"aspect_ratio","type":"string","required":true,"description":"目标画幅"},{"name":"style_prompt","type":"string","required":true,"description":"视觉风格基调"},{"name":"shot_size","type":"string","required":true,"description":"景别"},{"name":"camera_angle","type":"string","required":true,"description":"机位角度"},{"name":"talent_visuals","type":"string","required":true,"description":"达人神态与手持动作"},{"name":"product_name","type":"string","required":true,"description":"商品名称"},{"name":"location_lighting","type":"string","required":true,"description":"场景与布光描述"}]',
  '达人手持或上身种草分镜首帧生图模板'
),
(
  'ecom.video.i2v.product_macro',
  '商品质感微距展示图生视频模板',
  'user',
  '严格基于首帧商品画面自然延续运动，商品外形、包装文字、Logo 与颜色全程绝对锁死不变形，单镜时长 {{duration_sec}} 秒。\n商品与材质微动态：{{product_motion}}\n单一稳态运镜：{{camera_motion}}（仅允许极缓平滑推镜 / 15度以内轻弧线环绕 / 固定微距机位）\n商业质感与护栏：24fps 商业广告级细腻光影，慢速克制自然物理运动，严禁商品拉伸畸变、Logo 融化闪烁、多余物体凭空出现或画面跳切。',
  '[{"name":"duration_sec","type":"string","required":true,"description":"视频时长（秒）"},{"name":"product_motion","type":"string","required":true,"description":"材质/水珠/高光/滴落/飘动等物理微动态"},{"name":"camera_motion","type":"string","required":true,"description":"单一稳态运镜"}]',
  '电商商品微距与质感展示动静分离 I2V 模板'
),
(
  'ecom.video.i2v.ugc_dialogue',
  '达人手持口播带货稳态图生视频模板',
  'user',
  '严格基于首帧近景稳态延续，单镜时长 {{duration_sec}} 秒，真实自然的短视频种草口播状态。\n口播情绪与微表情：{{expression_shift}}，自然清晰的说话口型节奏、真诚眼神交流、轻微眨眼与小幅点头。\n手持商品稳态约束：手持「{{product_name}}」保持稳定或仅做极小幅度腕部微调（严禁大甩手、快速翻面或遮挡包装），保持五指结构与商品包装文字全程清晰不变形。\n镜头与稳定护栏：{{camera_motion}}（优先固定机位或极缓微推），真实肤质与自然光线，无面部融化、无嘴部畸变、无字幕水印。',
  '[{"name":"duration_sec","type":"string","required":true,"description":"镜头时长（秒）"},{"name":"expression_shift","type":"string","required":true,"description":"口播情绪与神态变化"},{"name":"product_name","type":"string","required":true,"description":"手持商品名称"},{"name":"camera_motion","type":"string","required":true,"description":"安全运镜（固定机位/极缓微推）"}]',
  '达人手持商品口播带货专用防崩坏 I2V 模板'
),
(
  'ecom.image.cover.high_ctr',
  '电商高点击 9:16 竖版封面底图模板',
  'user',
  '画幅 9:16，高点击率电商带货短视频主视觉封面底图，画面绝对干净、严禁自带任何文字/价格标签/Logo水印（顶部 25% 与底部 22% 留出干净虚化或纯色安全区，供后期加爆款大字标题）。\n品牌视觉基调：{{style_prompt}}\n核心吸睛主体：{{hero_subject}}（商品主体严格还原参考图比例与颜色，配合直观卖点视觉钩子）\n光影与色彩对比：{{color_hook}}（通透干净、高明度商业质感，一眼看清核心卖点）。',
  '[{"name":"style_prompt","type":"string","required":true,"description":"品牌视觉基调"},{"name":"hero_subject","type":"string","required":true,"description":"商品与核心视觉钩子构图"},{"name":"color_hook","type":"string","required":false,"description":"色彩对比与氛围光影"}]',
  '电商带货短视频竖版主视觉封面底图模板'
);

INSERT IGNORE INTO `ecom_prompt_meta` (`prompt_code`, `stage`, `category`, `style`, `model_family`, `scope`, `tags`, `negative_prompt`) VALUES
('ecom.brief.extract', 'brief', 'general', 'general', 'llm', 'platform', '["商品Brief","卖点提炼","合规"]', NULL),
('ecom.storyboard.split', 'script', 'general', 'ecom_ugc', 'llm', 'platform', '["爆款拆镜","3秒钩子","转化漏斗"]', NULL),
('ecom.compliance.check', 'compliance', 'general', 'general', 'llm', 'platform', '["广告法","违禁词","合规改写"]', NULL),
('ecom.image.product.studio', 'product_scene', 'general', 'ecom_studio', 'gemini_image', 'platform', '["商品锁形","棚拍","场景融合"]', '商品变形, Logo乱码, 包装文字错乱, 色差, 多余手指, 廉价塑料感, 杂乱背景, 水印, 贴纸价格标签, 多格拼贴'),
('ecom.image.ugc.keyframe', 'keyframe', 'general', 'ecom_ugc', 'gemini_image', 'platform', '["UGC种草","手持商品","安全区"]', '商品变形, Logo乱码, 手持穿模, 多余手指, 畸形手掌, 色差, 塑料磨皮, 画面文字, 字幕, 水印, 多格拼贴'),
('ecom.video.i2v.product_macro', 'video', 'general', 'ecom_studio', 'kling', 'platform', '["微距质感","动静分离","商品防变形"]', '商品扭曲变形, Logo融化闪烁, 包装文字畸变, 画面抖动, 突兀跳切, 多余文字水印'),
('ecom.video.i2v.ugc_dialogue', 'video', 'general', 'ecom_ugc', 'kling', 'platform', '["达人口播","手持稳态","防崩脸"]', '面部融化, 嘴部畸变, 商品变形, Logo模糊, 多余手指, 手部穿模, 剧烈晃动, 字幕水印'),
('ecom.image.cover.high_ctr', 'cover', 'general', 'ecom_tvc', 'gemini_image', 'platform', '["高点击封面","安全区留白"]', '文字, 标题, 价格标签, 促销贴纸, Logo水印, 商品变形, 色差, 杂乱背景, 多格拼贴');

-- ----------------------------------------------------------------------------
-- 4. 5 套电商带货工业化制片技能（写入平台共享表 ai_skill）
-- ----------------------------------------------------------------------------
INSERT IGNORE INTO `ai_skill` (`skill_code`, `name`, `description`, `instructions`, `trigger_type`, `tool_codes`, `mcp_server_codes`, `sort_no`, `status`, `remark`) VALUES
(
  'ECOM_VIDEO_PIPELINE',
  '电商带货视频全流程总编导（E1~E5 闸门）',
  'Nebula Commerce 电商带货视频工业化全流程总编导 Skill。负责将商品实拍图与卖点 Brief 端到端推进为高转化带货短视频（资产锁形 → 爆款公式拆镜与广告法合规体检 → 商品保真首帧审图 → 稳态微距/口播 I2V → MinIO 归档交付），严格执行 E1~E5 五道商业质量闸门。触发词：做带货视频、电商短视频、商品种草视频、生成带货分镜、ecommerce video pipeline。',
  '# Nebula Commerce · 电商带货全流程总编导（E1~E5）\n\n1. **E1 商品与达人定锚**：确认商品已上传真实清晰主图（`primaryAssetId` 锁定），达人与空镜场景状态为 `locked`。\n2. **E2 转化漏斗与广告法合规体检**：优先从 `list_formula_templates` 匹配爆款公式（PAS/UGC/开箱/TVC），拆镜后强制调用 `check_ecom_compliance` 拦截极限词与违规功效宣称，确保 S01 前 3 秒强钩子、口播字数 ≤ 时长×语速×0.9。\n3. **E3 商品保真多模态审图**：逐镜核查 6 项硬指标（商品比例一致、Logo 清晰无乱码、无色差、手握五指无穿模、达人五官稳定、底部 22% 与右侧 15% 安全区干净），选定最佳 Take。\n4. **E4 稳态运镜与永久归档**：使用 `ecom.video.i2v.product_macro` / `ecom.video.i2v.ugc_dialogue` 动静分离公式生成视频，严禁大幅甩动商品导致 Logo 糊化，合格视频立即归档 MinIO。\n5. **E5 交付与模板进化**：输出封面底图、口播字幕与合规报告；同类缺陷累计 ≥ 2 条记录到 `ecom_prompt_feedback` 触发模板进化。',
  'AUTO',
  '["list_products", "list_formula_templates", "save_ecom_project", "save_ecom_shots", "check_ecom_compliance", "get_ecom_project_pack", "select_ecom_shot_take"]',
  '["nebula-commerce"]',
  100,
  1,
  '电商带货全流程总入口'
),
(
  'ECOM_ASSET_STUDIO',
  '商品锁形与达人场景资产指导（闸门 E1）',
  '规范真实商品多视角实拍图上传与主图锁定、基于实拍图做棚拍/生活场景融合（严禁篡改包装与 Logo）、带货达人定妆与无人商业空镜建库。',
  '# Ecom Asset Studio（E1）\n- 严禁纯文生图捏造已有 SKU 的商品外观，必须以真实商品实拍图作为高权重参考图。\n- 商业场景参考图必须完全无人（空镜），避免污染后续带货镜头。',
  'MANUAL',
  '["save_product", "upload_product_asset", "list_talents", "list_scenes", "generate_product_scene_image"]',
  '["nebula-commerce"]',
  110,
  1,
  '阶段 0 · 商品锁形与资产定锚'
),
(
  'ECOM_SCRIPT_DIRECTOR',
  '电商爆款拆镜与合规导演（闸门 E2）',
  '按 PAS 痛点种草、UGC 素人口播、3 秒解压开箱、TVC 商业大片四大转化公式拆解 15~45s 带货分镜，执行广告法违禁词拦截与口播语速校验。',
  '# Ecom Script Director（E2）\n- 黄金 3 秒必须是痛点/反差/解压特写。\n- 单镜 2.5~5 秒、单镜单动作，口播语速按 5.0 字/秒留 10% 余量。\n- 所有口播与花字必须通过广告法合规检测。',
  'MANUAL',
  '["list_formula_templates", "save_ecom_shots", "check_ecom_compliance"]',
  '["nebula-commerce"]',
  120,
  1,
  '阶段 1 · 爆款公式拆镜与合规'
),
(
  'ECOM_KEYFRAME_QC',
  '商品保真首帧多模态审图质检（闸门 E3）',
  '围绕商品外形比例、Logo 清晰度、色差、手握贴合度、达人五官一致与抖音/小红书安全区留白 6 项硬指标执行亲眼审图与缺陷回流。',
  '# Ecom Keyframe QC（E3）\n- 重点拦截：product_distortion（商品变形）、logo_garbled（包装乱码）、color_shift（色差）、hand_clipping（手持穿模）、safe_zone_overflow（底部22%/右侧15%被遮挡）。',
  'MANUAL',
  '["get_ecom_project_pack", "generate_ecom_keyframe", "select_ecom_shot_take", "record_ecom_prompt_feedback"]',
  '["nebula-commerce"]',
  130,
  1,
  '阶段 2 · 商品保真多模态审图'
),
(
  'ECOM_MOTION_DIRECTOR',
  '电商稳态运镜与防变形 I2V 专家（闸门 E4）',
  '专为电商带货设计的图生视频动静分离运镜指南：商品微距质感动态（水珠/滴管/高光/织物）与达人手持稳态口播，严防包装融化与手部穿模。',
  '# Ecom Motion Director（E4）\n- 商品微距仅选单一极缓推镜或 15° 内轻弧线环绕。\n- 达人手持口播严禁大甩手、快速翻面，仅允许小幅腕部微调与自然微表情。',
  'MANUAL',
  '["get_ecom_prompt_template", "upload_ecom_media", "record_ecom_prompt_feedback"]',
  '["nebula-commerce"]',
  140,
  1,
  '阶段 3 · 电商稳态运镜与归档'
);
