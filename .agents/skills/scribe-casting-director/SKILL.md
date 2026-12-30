---
name: scribe-casting-director
description: >-
  Nebula Scribe 短剧视觉定妆指导 Skill（阶段 0 · 闸门 G1）。规范全剧画风圣经（Style Bible）、角色正脸锚点→多视角图生图防跑脸流程、场景空镜（无人）与道具特写定妆标准、音色卡配置，以及通过 list_casting_groups(includePreview=true) 亲眼审图并锁定定妆组。触发词：视觉定妆、角色定妆、画风圣经、生成三视图、定妆照、锁脸、casting。
---

# Nebula Scribe · 视觉定妆指导（Casting Director · Stage 0 / Gate G1）

定妆决定整部剧的视觉上限。**没有锁死定妆组，绝不进入分镜首帧制作。**

## 1. 第一步：锁定「全剧画风圣经（Style Bible）」

在生成任何一张图片之前，必须先调用 `save_casting(action="style_bible")` 确立全剧视觉宪法：

- **`aspectRatio`**：竖屏微短剧统一 `9:16`（横屏漫剧/解说用 `16:9`）。
- **`stylePrompt`（正向画风基调，40~80 字精炼词）**：明确写清「媒介质感 + 摄影风格 + 色彩影调 + 皮肤/材质细节」，例如：
  > 电影级真人实拍质感，35mm 变形宽银幕镜头浅景深，青冷环境光与暖琥珀点光源对比，真实皮肤纹理与布料垂感，微胶片颗粒，无动漫感、无塑料磨皮。
- **`negativePrompt`（全局负向词）**：必须包含基础防崩坏词：
  > 多余手指, 畸形手掌, 肢体扭曲, 画面文字, 字幕, Logo水印, 拼贴多格, 过曝死白, 塑料磨皮感, 画面模糊。

---

## 2. 角色定妆铁律：「先正脸锚点，再图生图扩视角」

严禁把同一角色的正面、全身、侧颜各自独立文生图（100% 跑脸换人！）。必须严格执行两阶段法：

### Step A：生成正面锚点图（Front Anchor）
1. 从提示词工坊读取 `scribe.image.casting.character`（`get_prompt_templates` 或 MCP 原生 Prompt）。
2. 为角色创建图集组：`save_casting(action="group", workId, characterId, name="造型名·如黑衣常服", aspectRatio="9:16", visualPrompt=..., negativePrompt=...)`。
3. 调用 `generate_casting_image` 生成第 1 张 **正面近景/特写锚点图**：
   - `role: "front"`
   - `isPrimary: true`
   - 构图要求：单人正面平视、眼神清晰直视或微侧、面部无大面积阴影遮挡、素雅低干扰背景、光线均匀清晰，便于后续作为所有分镜的“人脸参考锚”。

### Step B：基于锚点图扩展多视角（Reference-Guided i2i）
- 后续生成 `full_body`（全身服化道）、`turnaround`（三视图）、`profile`（侧颜）或 `expression`（情绪神态）时，**必须传入 `referenceImageIds: [正脸锚点图ID]`** 走图生图编辑接口！
- 在 `prompt` 的 `consistency_instruction` 段明确写明：
  > 严格保持参考图人物的五官比例、眉眼间距、发型与面部轮廓完全一致，仅调整机位景别/姿态/视角。

### Step C：配置角色音色卡（Voice Casting）
- 同步调用 `save_casting(action="voice")` 设定 `voiceTone`、`speakingRate`（中文短剧常规 4.2~5.0 字/秒，冷峻慢语速 3.6~4.0，急促争吵 5.2~5.8）与 `emotionStyle`，供阶段 1 分镜台自动校验台词是否超速。

---

## 3. 场景与道具定妆规范

1. **场景定妆（`location`，使用 `scribe.image.casting.location`）**：
   - **硬性铁律：画面必须完全无人（空镜）！** 一旦场景参考图里混入路人，后续分镜引用该场景做图生图时会把路人污染进主角镜头。
   - 优先出 1 张 `establishing`（空间全景定调图，设为主图）+ 1 张 `lighting`（重点机位/关键时段布光图）。
   - 画面须留出人物站位通道与明显前景/中景/远景纵深。
2. **关键道具定妆（`item`，使用 `scribe.image.casting.item`）**：
   - 对反复出现的核心道具（怀表、玉佩、契约、武器等），出 1 张高精度特写 `detail` 图，明确材质、磨损、刻字/花纹细节，防止每镜道具长得不一样。

---

## 4. 闸门 G1：多模态亲眼审图与锁定

每完成一个定妆组，**必须**执行审图闭环：

1. 调用 `list_casting_groups(workId, groupId, includePreview=true, maxEdge=512)` 亲眼查看全部缩略图。
2. 逐项核对 **G1 质检表**：
   - [ ] 单幅完整画面（非多格拼贴、无黑边、无多余文字/水印）
   - [ ] 角色五官与主图一致、年龄感符合设定、无斗鸡眼/面部不对称
   - [ ] 若露手：严格五指自然，无融化粘连
   - [ ] 服装材质、领口/配饰细节跨视角统一
   - [ ] 场景定妆完全无人且光影色温符合全剧画风圣经
3. 选出最稳的一张调用 `save_casting(action="set_primary_image", workId, groupId, imageId)` 设为主参考图。
4. 全部合格后调用 `save_casting(action="group", workId, groupId, status="locked")` 锁定该组；若发现明显模板缺陷，调 `manage_prompt_template(action="feedback", promptCode="scribe.image.casting.character", feedbackType="refine_issue", feedbackText=...)` 回流提示词工坊。
