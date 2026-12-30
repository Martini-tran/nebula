---
name: scribe-i2v-motion-director
description: >-
  Nebula Scribe 图生视频（I2V）运镜提示词与防崩坏专家 Skill（阶段 3~4 · 闸门 G4）。核心落地「动静分离」提示词公式、对口型镜头安全运镜规范、主流视频模型（Kling / Seedance / Gemini Omni）语法速查、首尾帧过渡控制、常见崩坏阶梯修复矩阵，以及通过 save_shot_media / 流式上传永久归档至 MinIO。触发词：图生视频、生成视频、运镜提示词、视频崩坏修复、首尾帧、i2v、kling、seedance、video prompt。
---

# Nebula Scribe · 图生视频运镜与防崩坏专家（I2V Motion Director · Stage 3~4 / Gate G4）

把一张高质量首帧变成“电影级、不崩脸、不鬼畜”的视频，秘诀在于：**让视频模型只专注「怎么动」，不要让它重新猜「画什么」。**

## 1. 核心铁律：I2V「动静分离」四段式公式

图生视频（Image-to-Video）已有首帧作为全部视觉外观基准。**严禁把首帧里的外貌、服装、背景陈设再大段抄一遍**（重复描写会导致模型试图“重画”人物从而引发面部融化和纹理闪烁！）。

标准 I2V 提示词只写以下 4 段（总长度控制在 **60~140 中文字符 / 40~80 英文词** 最稳）：

```text
[主体单一动作] + [次级物理反馈] + [单一明确运镜] + [节奏与稳定护栏]
```

1. **主体单一动作（1 镜只做 1 件事）**：
   - 用具体可观测的身体微动作，而非抽象心理词：
   - ❌ 错误：“林舟心里非常震惊，怀疑这块表和自己失踪的妹妹有关，于是慢慢抬头看向门外。”
   - ✅ 正确：“前景黑衣男子垂眼看着手中青铜怀表，右手拇指缓缓拨开表盖，随后瞳孔微缩、呼吸一滞，缓缓抬眼望向镜头左前方。”
2. **次级物理反馈（让画面立刻变“电影感”）**：
   - 加入 1~2 处自然物理微动态，极大降低“纸片人/PPT 感”：
   - 例如：窗外冷雨沿玻璃滑落、额前碎发随气流微动、桌面暖灯火苗轻曳、衣领随呼吸轻微起伏、微尘在光束中缓慢飘浮。
3. **单一明确运镜（一镜一运镜，绝不叠 Buff）**：
   - ❌ 错误：“先推近再左摇然后环绕360度最后俯拍拉远。”（100% 画面空间撕裂）
   - ✅ 正确：从以下安全运镜里**只选一种**：
     - 情绪递进 / 揭示细节：`缓慢平滑推镜（slow smooth dolly push-in）`
     - 对白近景 / 稳态特写：`固定三脚架机位，极微弱呼吸感（locked-off static tripod shot）`
     - 环境揭示 / 孤独抽离：`匀速缓拉（steady slow pull-out）`
     - 视线引导 / 人物移动：`水平匀速跟拍 / 轻微横摇（gentle tracking / slow pan）`
4. **节奏与稳定护栏**：
   - 明确动作速度（`慢速、克制、电影级 24fps 自然运动`）与防崩坏约束（`保持人物五官、服装与背景建筑结构全程稳定不变形，无闪烁、无突兀剪辑、无多余文字`）。

---

## 2. 场景化模板路由（优先复用提示词工坊）

可直接调用 `get_prompt_templates` 或 MCP 原生 Prompt 渲染对应视频模板：

| 镜头类型 | 选用模板编码 | 安全运镜与幅度规范 |
| :--- | :--- | :--- |
| 常规动作 / 氛围推镜 / 空镜 | `scribe.video.i2v.cinematic` | 单一动作 + 物理微动态 + 缓推/缓拉/微摇，时长 4~5s |
| **实拍对口型（`lipsync`）** | `scribe.video.i2v.dialogue` | **强约束**：景别 `closeup/medium_close`，机位 `static` 或极缓 `push_in`，主体仅限自然说话口型、眨眼、微点头与细微手势；**严禁大转身、大挥手、大幅度运镜** |
| 大幅度走位 / 道具变形 / 镜间无缝接力 | `scribe.video.i2v.transition` | 优先走 **首尾帧模式（First-Last Frame）**：先用首帧和目标尾帧锁定起止画面，提示词只描述中间过渡轨迹与平滑变速 |

### 2.1 平台过审策略选择门（Ask-First Gate）

在首次为某集设计或批量改写 `videoPrompt` 之前，**若用户尚未明确指定平台过审策略或“不使用策略”**，请先列出 `get_prompt_templatess(prefix="scribe.video.policy.")`（或 `get_drama_context` 返回的 `availableVideoPolicies`）供用户选择：
- `scribe.video.policy.google_veo` — 谷歌 Veo / Gemini 视频防拒审策略（专防 Google Safety Filter 误杀、未成年人词/双关词拦截）
- `scribe.video.policy.general` — 视频生成通用防拒审策略（Veo / 可灵 / Seedance 通用防拦截）
- `scribe.video.policy.douyin` — 抖音 / 红果短剧过审策略
- `scribe.video.policy.wechat` — 微信视频号过审策略
- `scribe.video.policy.overseas` — 出海短剧过审策略（TikTok / ReelShort）
- 或「不使用合规模板（保持原剧本风格）」

待用户确认后，再将所选策略模板叠加到 `scribe.video.i2v.*` 运镜模板中生成最终提示词。

---

## 3. 主流视频模型提示词适配速查

| 目标模型 | 提示词偏好与最佳实践 | 避坑重点 |
| :--- | :--- | :--- |
| **Kling（可灵 2.x / 3.0）** | 极擅长中文电影语境与克制微表情；支持清晰区分「主体动作 + 镜头运动」；5s 档最稳 | 单段动作不要超过 2 拍；大幅度手部特写配合 `negativePrompt` 排除畸变 |
| **Seedance（即梦）** | 镜头节奏感与动态张力强，支持多动作短衔接与强情绪表演 | 情绪词不要堆砌过度导致夸张浮夸；对话镜务必显式声明「克制自然微表情」 |
| **Gemini Omni（`gemini-omni-1.2-flash`）** | 极佳遵循物理规律、首尾帧过渡与原生环境音/声效同步 | 可在提示词末尾附带自然环境声描述（雨声、金属表盖弹开清脆声），避免与后期配音打架时再静音处理 |

---

## 4. 闸门 G4：常见崩坏诊断与阶梯修复矩阵

生成出片后**必须检查**（首尾帧连贯性、五官稳定度、手部与道具物理穿帮、动作是否演完）。若不合格，**禁止原样盲抽**，按以下矩阵精准修复（单镜最多重试 3 次）：

| 翻车现象 | 根因诊断 | 精准修复动作 |
| :--- | :--- | :--- |
| **面部融化 / 越动越不像主角** | 运镜太快、侧脸转幅过大，或在提示词里重抄了外貌词 | 删掉外貌静态描写；改为 `static` 或极缓 `push_in`；限制头部转角在 15° 内 |
| **多手指 / 拿道具穿模** | 复杂手部抓握动作跨度过大 | 拆成“手已握稳道具”的首帧 + 小幅度腕部微动；或改用**首尾帧过渡**锚定终点手势 |
| **画面几乎不动（PPT 感）** | 动作描述太抽象，缺少物理动词 | 补 1 个具体身体动词（抬眼/轻推/转身）+ 1 个环境物理反馈（雨滴/发丝/光影） |
| **镜头乱飞 / 场景结构扭曲** | 同一句写了多个矛盾运镜词或 `handheld` 太剧烈 | 删除多余运镜词，只保留单一 `slow dolly push-in` 或 `static` |
| **动作演到一半被截断** | 单镜塞了 ≥ 2 个连续动作 | 回到阶段 1 拆为两镜，或删去前置动作，让首帧直接从动作中段起拍 |

---

## 5. 永久归档规范（严禁裸存外部临时链接）

可灵、即梦、Runway 等外部生成的视频直链通常在数小时~数天内过期。生成合格视频后，**必须立即永久归档至站内 MinIO 并写入镜头 Take**：

1. **≤ 15MB 短视频或外部临时直链**：直接调用 MCP 工具 `save_shot_media`：
   ```json
   {
     "workId": "<作品ID>",
     "episodeId": "<分镜集ID>",
     "shotId": "<镜头ID>",
     "videoUrl": "<外部临时直链或传 videoBase64>",
     "persistToStorage": true,
     "label": "Take 02 · Kling 2.1",
     "model": "Kling 2.1",
     "select": true,
     "nextStatus": "video_ready"
   }
   ```
   > 若未单独传 `imageUrl`，服务端会自动继承该镜头现有选定首帧作视频封面，前端分镜台与动态预演（Animatic）立刻支持真视频播放。
2. **15MB ~ 100MB 本地高清视频**：直接用相同 `apikey` 请求头走流式表单上传（零上下文开销）：
   ```bash
   curl -sS -X POST "https://scribe.orccode.com/api/scribe/media/works/<WORK_ID>/episodes/<EPISODE_ID>/shots/<SHOT_ID>/takes/upload" \
     -H "apikey: <USER_API_KEY>" \
     -F "file=@shot01.mp4" \
     -F "label=Take 02 · Kling 2.1" \
     -F "model=Kling 2.1" \
     -F "select=true"
   ```
3. **缺陷回流**：若某类视频模板反复出现同样动效问题，调用 `manage_prompt_template(action="feedback", promptCode="scribe.video.i2v.cinematic", feedbackType="refine_issue", feedbackText=...)` 沉淀到「提示词工坊」。
