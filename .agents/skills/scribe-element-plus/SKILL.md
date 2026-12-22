---
name: scribe-element-plus
description: >-
  Enforces using Element Plus components instead of hand-rolling UI primitives
  (selects, dropdowns, popovers, dialogs, buttons, inputs, switches, tabs,
  tooltips, etc.) in Nebula frontend projects (especially ui/nebula-scribe).
  Trigger whenever creating or modifying Vue components, forms, toolbars,
  menus, modals, or settings panels in ui/nebula-scribe.
---

# Nebula Scribe · Element Plus 组件规范

## 核心原则

在 `ui/nebula-scribe`（及 Nebula Vue 3 前端项目）中，**所有通用基础 UI 控件必须使用 Element Plus，禁止手写原生 `<select>` 或重复造轮子**（例如自写下拉菜单、自写弹窗遮罩、自写浮层定位、自写分段器、自写开关等）。

仅以下强业务语义组件允许自定义封装，且其内部的基础交互控件仍需使用 Element Plus：
- 写作台稿纸编辑区、卷章目录树、作品卡片、设定卡片
- 品牌标识（`BrandMark`）、滑块验证码（`SliderCaptcha`）、空/错/加载态业务占位

---

## 组件选用对照表

| 场景 | 必须使用 | 禁止手写 |
| :--- | :--- | :--- |
| 下拉选择（作品切换、章节状态、分类、排序） | `ElSelect` + `ElOption` | 原生 `<select>` / 自写下拉列表 |
| 头像菜单 / 更多操作下拉菜单 | `ElDropdown` + `ElDropdownMenu` + `ElDropdownItem` | 手写 `position: absolute` 菜单 + `document` 点击监听 |
| 排版设置 / 工具浮层 | `ElPopover` | 手写浮层定位 + 外部点击关闭 |
| 弹窗（新建作品、确认弹窗） | `ElDialog` / `ElMessageBox` | 手写 `.mask` 全屏遮罩 |
| 二次删除确认 | `ElPopconfirm` / `ElMessageBox.confirm` | 手写行内确认状态机（除非特殊布局要求） |
| 按钮 / 图标按钮 | `ElButton`（`type`、`plain`、`text`、`link`、`size`） | 仅在极简图标触发器时可配合基础类 |
| 输入框 / 搜索框 / 多行文本 | `ElInput`（`clearable`、`prefix-icon`、`type="textarea"`） | 手写带清除/图标包装的 `<input>` |
| 分段切换（主题、字号、行距、宽度） | `ElSegmented` / `ElRadioGroup` | 手写分段按钮组 |
| 开关 / 复选框 | `ElSwitch` / `ElCheckbox` | 手写 toggle 样式 |
| 抽屉（移动端目录、右侧抽屉） | `ElDrawer` | 手写固定定位抽屉 + 遮罩 |
| 标签 / 徽标 | `ElTag` / `ElBadge` | 重复定义各色 pill 样式 |
| 轻提示 / 悬浮提示 | `ElMessage` / `ElTooltip` | `window.alert` / 仅靠原生 `title` |

---

## 引入与注册规范

1. **显式按需引入组件**：在 SFC 的 `<script setup lang="ts">` 中直接从 `element-plus` 导入所需组件与方法，避免全量 `app.use(ElementPlus)` 增大首屏体积：
   ```ts
   import { ElSelect, ElOption, ElButton, ElDropdown, ElDropdownMenu, ElDropdownItem, ElMessage } from 'element-plus'
   ```
2. **无需重复引入样式**：`ui/nebula-scribe/src/main.ts` 已全局加载 `element-plus/dist/index.css` 并在其后加载 `src/styles/element-bridge.scss`。

---

## 主题与样式桥接规范

1. **三套主题自动跟随**：
   - 颜色令牌集中在 `ui/nebula-scribe/src/styles/themes/`（`_light.scss`、`_paper.scss`、`_dark.scss`）；
   - 结构令牌（圆角、字族、动效）集中在 `ui/nebula-scribe/src/styles/tokens.scss`；
   - `ui/nebula-scribe/src/styles/element-bridge.scss` 负责把 `--el-*` 变量映射到 Scribe 令牌（含圆角、背景、边框、文字、主色、状态色）。
2. **禁止硬编码色值**：业务页面和组件里不得写死 `#dc2626`、`#fff` 等颜色，一律使用 `--color-*` 语义变量。
3. **全局统一微调，不散落覆盖**：如果某个 Element Plus 组件（如 `ElSelect` 下拉面板、`ElDialog` 圆角、`ElButton` 阴影）需要适配项目极简风格，统一写在 `src/styles/element-bridge.scss` 中，**不要**在各个业务 `.vue` 文件里重复写 `:deep(.el-*)` 覆盖样式。

---

## 实施检查清单

提交前端改动前，确认：
- [ ] 没有新增原生 `<select>` 或手写下拉/浮层/弹窗遮罩
- [ ] 新增的 Element Plus 组件在 `浅色 / 纸张 / 深色` 三套主题下对比度清晰、圆角一致
- [ ] `npm --prefix ui/nebula-scribe run build`（`vue-tsc -b && vite build`）通过且无类型错误
