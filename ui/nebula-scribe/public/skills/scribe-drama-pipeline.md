---
name: scribe-drama-pipeline
description: >-
  Nebula Scribe 短剧视频工业化全流程总编导 Skill。负责将小说章节或剧情大纲端到端推进为高质量短剧成片（定妆 → 拆镜 → 首帧抽卡审图 → 图生视频运镜 → 归档与多平台发行），严格执行 G1~G4 四道质量闸门、成本与重试预算控制及提示词工坊持续优化闭环。触发词：做短剧、小说转视频、生成一整集视频、短剧全流程制作、按规范出片、short drama pipeline。
---

# Nebula Scribe · 短剧全流程总编导（Master Pipeline）

本 Skill 是短剧视频制作的**总入口与质量闸门控制器**。执行任意阶段前，先读取对应的专业子 Skill，禁止跳步出片。

## 1. 专业子 Skill 路由表

| 当前阶段 | 必须加载的子 Skill | 对应质量闸门 |
| :--- | :--- | :--- |
| **阶段 0 · 视觉宪法与定妆** | `scribe-casting-director` | **G1 定妆锁死**（主图通过审图、组状态 `locked`） |
| **阶段 1 · 导演级拆镜** | `scribe-storyboard-director` | **G2 节奏与绑定体检**（钩子/张力/语速/定妆绑定 100%） |
| **阶段 2 · 首帧抽卡与审图** | `scribe-keyframe-qc` | **G3 多模态亲眼审图**（`includePreview=true` 逐镜过检并选 Take） |
| **阶段 3~4 · 图生视频与归档** | `scribe-i2v-motion-director` | **G4 成片动效质检与永久归档**（零临时外链、防崩坏） |
| **阶段 5 · 音画合成与发行** | 本 Skill 第 4 节 + 封面/发行工具 | **G5 交付清单**（SRT/配音/封面安全区/多平台排期） |

---

## 2. 启动前必做：态势感知（Context Bootstrap）

接到制作任务后，**第一步**必须摸清当前作品进度，严禁盲目新建重复数据：

1. 读取作品圣经与目录：调用 `get_work_bible(workId)`（或读只读资源 `scribe://works/{workId}/bible`）。
2. 检查记忆与一致性：调用 `get_writing_context(workId)` 确认人物最新外貌/伤势/道具状态，杜绝吃书。
3. 检查现有定妆与分镜集：调用 `list_casting_groups(workId)` 与 `get_drama_context(workId)`。
4. 向用户（或内部执行计划）汇报当前所处阶段，**从最早未通过闸门的阶段开始推进**：
   - 未设画风圣经或主角未锁主图 → 先走 `scribe-casting-director`（过 **G1**）。
   - 分镜集为空或存在语速超标/未绑定定妆组 → 先走 `scribe-storyboard-director`（过 **G2**）。
   - 镜头缺少首帧或未做多模态审图选主图 → 先走 `scribe-keyframe-qc`（过 **G3**）。
   - 首帧已全部过检 → 走 `scribe-i2v-motion-director` 生成动态视频并归档（过 **G4**）。

---

## 3. 四道强制质量闸门（不可跳过）

### 闸门 G1：视觉定妆锁定
- 全剧 `styleBible` 已配置（明确画幅、色调、镜头质感、负向排除词）。
- 本集出场的所有核心角色、主要场景、关键道具均已有定妆图集组，且组内至少 1 张经 `list_casting_groups(includePreview=true)` 审图通过的**主参考图（`isPrimary=true`）**。
- 定妆组状态已设为 `locked`；所有出场角色已配置 `save_casting(action="voice")` 音色卡与基准语速。

### 闸门 G2：分镜节奏与绑定体检
- S01 必须为 `hook`（前 3 秒强冲突/悬念），末镜必须为 `cliffhanger`（强卡点）。
- 不存在连续 3 镜 `tension <= 2` 的拖沓段落。
- 单镜时长控制在 `3~6 秒`（极少超过 `8 秒`），且有台词的镜头满足：`台词净字数 ≤ durationSec × speakingRate × 0.9`（留 10% 呼吸余量）。
- 100% 镜头已绑定出场 `characterBindings` 与 `locationGroupId`。

### 闸门 G3：首帧多模态亲眼审图
- 所有镜头至少产出 1 张首帧；重点镜（钩子镜、爆点镜、人物近景）建议抽 2 版 Take。
- 必须调用 `get_drama_context(workId, episodeId, shotId, includePreview=true, allTakes=true)` 亲眼对比缩略图，核查 6 项硬指标（手部五指、面部一致、构图留白、光影连贯、零伪文字、服化统一），再调 `save_shot_media(action="select_take")` 选定入片版本。
- 若发现同类瑕疵反复出现，**必须**调用 `manage_prompt_template(action="feedback")` 记入「提示词工坊」。

### 闸门 G4：成片动效质检与永久归档
- 每条生成视频均经过「无面部融化、无多余肢体、无物理穿帮、动作与首帧衔接自然」检验。
- 所有外部临时直链均已通过 `save_shot_media(persistToStorage=true)`（≤15MB）或流式上传接口 `/api/scribe/media/works/{workId}/episodes/{episodeId}/shots/{shotId}/takes/upload`（≤100MB）永久转存至站内 MinIO 并回写对应镜头 Take，镜头状态推进至 `video_ready` 或 `approved`。

---

## 4. 成本控制、并发护栏与单集收官交付

1. **生图与生视频重试预算**：
   - 单镜首帧抽卡最多 **3 次**；连续 2 次同一缺陷（如多手指、跑脸）必须先改提示词或参考图，禁止盲目原样重试。
   - 单镜视频生成最多 **2~3 次**；第 1 次动态崩坏时，按 `scribe-i2v-motion-director` 降阶策略（降动作幅度 → 改固定机位 → 改首尾帧控制）调整后再试。
   - 通过 MCP 调用站内 `generate_storyboard_keyframe` 时建议逐镜串行或低并发（≤2），避免触发上游网关限流。
2. **阶段 5 · 封面与发行交付**：
   - 使用 `scribe.image.episode.cover` 模板 + `generate_image(saveAsEpisodeCover=true, aspectRatio="9:16")` 生成竖版主视觉封面（顶部 22% 留干净安全区，严禁自带文字）。
   - 调用 `save_distribution` 更新本集制片阶段（`ready` / `published`）、付费解锁策略与各平台定制爆点标题、话题标签。
3. **每集收官复盘（提示词工坊自进化）**：
   - 一集制作完成后，查看本集记录的 `refine_issue` 缺陷反馈；若某类模板（如 `scribe.image.storyboard.keyframe` 或 `scribe.video.i2v.cinematic`）累计 ≥ 2 条同类瑕疵，调用 `manage_prompt_template(action="optimize")` 生成 `vNext` **草稿版**，提醒用户在前端 `/prompts`（提示词工坊）查看 Diff 并决定是否发布。
