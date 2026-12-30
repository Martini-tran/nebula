---
name: scribe-keyframe-qc
description: >-
  Nebula Scribe 短剧首帧关键帧制作与多模态审图质检 Skill（阶段 2 · 闸门 G3）。规范分镜首帧生图提示词拼装、定妆参考图与镜间连贯性控制、使用 get_drama_context(includePreview=true) 进行 6 项硬指标亲眼审图、自动调用 save_shot_media(action="select_take") 选定主图，以及将缺陷回流至提示词工坊持续进化。触发词：生成首帧、分镜生图、首帧审图、挑主图、选 Take、keyframe qc。
---

# Nebula Scribe · 首帧制作与多模态审图质检（Keyframe QC · Stage 2 / Gate G3）

**首帧质量 = 图生视频质量的天花板。** 只要首帧里脸对了、手对了、构图稳了、光影统一了，后面的视频生成成功率会飙升。

## 1. 首帧生图规范

1. **先读模板与上下文**：
   - 调用 `get_drama_context(workId, episodeId)` 获取本集全部分镜、画风圣经与绑定定妆组。
   - 调用 `get_prompt_templatess(promptCode="scribe.image.storyboard.keyframe")` 获取当前生效的分镜首帧模板与负向词。
2. **首帧提示词必须「定格最佳起始瞬态」**：
   - 首帧不是“全过程描述”，而是**动作即将开始或情绪蓄势的定格一帧**（例如：准备拨开怀表翻盖的手指刚触到表扣，而不是“先伸手再翻开再震惊”）。
   - 显式声明：**单幅完整画面、无多格漫画、无字幕、无水印、无对话气泡**。
   - 画面上下留出字幕与短剧 UI 安全区（9:16 竖屏底部 18% 避免放置关键信息/手部细节）。
3. **参考图绑定策略**：
   - 常规镜头：调用 `generate_storyboard_keyframe(workId, episodeId, shotId, prompt=..., useBoundReferences=true)`，平台会自动拉取本镜绑定角色与场景的主定妆图（最多 3 张）做一致性图生图并落入 Takes 池。
   - 重点镜头（S01 钩子镜、高潮特写镜）：建议生成 **2 版 Take** 供后续多模态对比择优。
   - 串行或低并发执行（单次 ≤ 2 并发），避免触发上游图像模型限流。

---

## 2. 闸门 G3：多模态「亲眼审图」6 项硬指标

生成首帧后，**严禁不看图直接进入视频阶段**。必须调用：
```
get_drama_context(workId, episodeId, shotId=<镜头ID>, includePreview=true, allTakes=true, maxEdge=512)
```
查看平台返回的压缩 JPEG 缩略图（MCP `ImageContent`），逐镜按以下 6 项硬指标打分：

| 序号 | 检查项 | 合格标准 | 常见缺陷标签（`issueTag`） |
| :--- | :--- | :--- | :--- |
| 1 | **手部与肢体解剖** | 若出现手部：严格五指自然、无粘连/多指/反关节 | `hands_anatomy` |
| 2 | **面部与角色一致性** | 五官比例、发型、年龄与主定妆锚点一致；眼神有焦点不斗鸡 | `face_consistency` |
| 3 | **构图与景别吻合** | 景别（特写/近景/中景/全景）与剧本要求一致，无截头断肢，字幕区留白合理 | `composition` |
| 4 | **光影与画风统一** | 色温、主光源方向、影调质感符合全剧 `styleBible` 且与相邻镜连贯 | `lighting` / `style_drift` |
| 5 | **画面纯净度** | 零乱码文字、零字幕条、零 Logo 水印、非多格拼贴 | `text_artifact` |
| 6 | **服化道连贯** | 服装款式/颜色/领口配饰、核心道具造型与上一镜和定妆组一致 | `style_drift` |

---

## 3. 选主图、不合格重修与反馈闭环

1. **多版择优**：
   - 当某镜头有 2+ 版 Take 时，对比缩略图选出综合得分最高且无硬伤的版本，直接调用：
     `save_shot_media(action="select_take", workId, episodeId, shotId, takeId=<胜出ID>, nextStatus="keyframe_ready")`
   - 若一发入魂选定满意版本，可调用 `manage_prompt_template(action="feedback", promptCode="scribe.image.storyboard.keyframe", feedbackType="adopted", workId=workId)` 累计正向采纳指标。
2. **不合格处理（单镜上限 3 次）**：
   - **小瑕疵**（仅多手指、局部文字、轻微欠曝）：保留该图构图，通过精修重绘（前端 `ImageRefineDialog` 或以该首帧 + 定妆锚点图做 i2i 局部修正）生成新 Take，再重新审图。
   - **大翻车**（严重跑脸、完全搞错景别/站位、多格拼贴）：简化提示词里的动作冲突、强化景别与定妆参考描述，重新生成 Take。
3. **缺陷强制回流「提示词工坊」**：
   - 凡是因模板短板导致的翻车，**必须**调用：
     ```
     manage_prompt_template(action="feedback", 
       promptCode="scribe.image.storyboard.keyframe",
       feedbackType="refine_issue",
       issueTag="<表内对应标签>",
       feedbackText="<具体问题与有效修复写法>",
       workId=workId
     )
     ```
   - 累计同类缺陷 ≥ 2 条时，可调 `manage_prompt_template(action="optimize", promptCode="scribe.image.storyboard.keyframe", goal=...)` 自动生成 `vNext` 草稿供人工审核发布。
