---
name: scribe-storyboard-director
description: >-
  Nebula Scribe 短剧分镜导演 Skill（阶段 1 · 闸门 G2）。将小说章节拆解为高留存竖屏短剧分镜脚本，严格执行前 3 秒黄金钩子、单镜单动作时长、张力走势起伏、台词语速防超标公式、相邻镜头续接关系与定妆组 100% 绑定规范。触发词：拆镜、分镜脚本、小说转分镜、短剧节奏体检、storyboard。
---

# Nebula Scribe · 短剧分镜导演（Storyboard Director · Stage 1 / Gate G2）

好的视频不是“生成出来的”，而是**拆镜拆出来的**。把复杂段落拆成清晰、可拍、单动作的短镜，后续首帧与图生视频的成片率会直接翻倍。

## 1. 拆镜前必读上下文

1. 调用 `get_work_bible(workId)` 获取全剧画风圣经与角色音色卡（特别是每个角色的 `speakingRate`）。
2. 调用 `list_casting_groups(workId)` 获取所有已定妆角色、场景、道具的 `characterId` 与 `groupId`。
3. 调用 `get_chapter(workId, chapterId)` 读取原文章节段落（按自然段 1-indexed 锚定 `sourceParagraphs`）。
4. 若分镜集已存在，先调 `get_episode_pack(workId, episodeId)` 查看已有镜头；记住 `save_episode_shots` 有防覆盖保护，确认合并后才传 `overwrite=true`。

---

## 2. 竖屏微短剧 6 条拆镜铁律

### 铁律 1：黄金结构（60~90 秒 / 12~18 镜为佳）
- **S01（0~3 秒，`beatType="hook"`，`tension >= 4`）**：开篇即高能——强视觉冲击、反转台词或悬念特写，严禁用慢悠悠的空镜或大段旁白开场。
- **中段推进**：禁止连续 3 个镜头 `tension <= 2`；每 15~20 秒必须有一次冲突升级（`conflict`）或信息反转（`twist` / `climax`）。
- **末镜（`beatType="cliffhanger"`，`tension = 5`）**：在危机爆发瞬间、揭晓一半或震惊眼神处戛然而止，留钩子导流下一集。

### 铁律 2：单镜单动作（I2V 成败生死线）
- **单镜时长控制在 `3~6 秒`**（动作极简特写 3s，常规对白/表演 4~5s，复杂推镜/环境揭示 6s，极少超过 8s）。
- **每镜只安排 1 个核心物理动作**（例如“推开怀表翻盖”是一镜，“盯着刻字瞳孔骤缩”是下一镜）。严禁在一镜里塞进“推门进屋→走到柜台→拿起怀表→打开翻盖→大惊失色”，视频模型必然崩坏！

### 铁律 3：台词语速硬核公式（杜绝口型鬼畜）
- 对白镜头（`voiceMode = "lipsync"` / `"vo"` / `"os"`）必须校验：
  $$\text{台词净字数} \le \lfloor \text{durationSec} \times \text{speakingRate} \times 0.9 \rfloor$$
- 示例：`durationSec = 4`，角色语速 `4.5 字/秒` → 单镜台词上限约 **16 字**。超出则拆成两镜，或将后半句做 `l_cut`（画切反应镜、声留原话）。
- **`lipsync`（实拍对口型）镜头安全景别**：仅使用 `closeup` / `medium_close` / `medium`，机位 `eye` / `ots`，运镜限制在 `static` / `push_in` / `pull_out`；**严禁在 `wide`（大远景）或 `handheld`（剧烈手持）里做实拍对口型**。

### 铁律 4：景别交替与视听节奏
- 避免连续 3 镜相同景别；遵循「建立空间（`wide`/`full`）→ 关系互动（`medium`/`ots`）→ 情绪爆点（`closeup`/`extreme_closeup`）」的呼吸感。
- 关键道具揭示给 `extreme_closeup`（大特写）+ `static` 或极缓 `push_in`。

### 铁律 5：显式声明镜间续接关系（`continuity`）
- `cut`：常规硬切。
- `carry_tail`：**首尾帧接力**（下一镜紧接上一镜尾帧动作/机位延续，务必在 `transitionNote` 写明承接点，供首帧/视频阶段复用参考帧）。
- `shot_reverse`：双人对话正反打（保持 180° 轴线不跳轴，说明角色朝向左/右）。
- `j_cut` / `l_cut`：声先画后 / 画先声后，提升短剧紧凑度。

### 铁律 6：100% 绑定定妆资产与结构化提示词
- 每个镜头必须填齐：
  - `characterBindings`：`[{ characterId, groupId }]`（精确到该场次所穿造型组）
  - `locationId` + `locationGroupId`
  - `itemIds`（出现关键道具时绑定）
  - `visualAction`：清晰的画面构图与瞬时动作（给导演与首帧阶段看）
  - `videoPrompt`：先留给图生视频阶段的「动静分离」动态运镜说明（详见 `scribe-i2v-motion-director`）

---

## 3. 闸门 G2 自检清单（落库前逐项确认）

调用 `save_episode` 与 `save_episode_shots` 前检查：
- [ ] S01 为 `hook` 且张力 ≥ 4，末镜为 `cliffhanger` 且张力 ≥ 4
- [ ] 无连续 3 镜低张力（`tension <= 2`）
- [ ] 全部对白镜满足台词字数 ≤ `durationSec × speakingRate × 0.9`
- [ ] 无单镜多动作堆砌（每镜 3~6s，单一清晰动作）
- [ ] 全部出场角色与场景 100% 绑定了已锁定定妆 `groupId`
- [ ] `sourceChapterId` 与 `sourceParagraphs` 锚定清晰，方便在分镜台左侧对照原文
