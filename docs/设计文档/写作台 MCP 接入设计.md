# Nebula Scribe 写作台 MCP 接入设计 v1

> 本文档记录 Nebula Scribe 小说创作与短剧制片工作台的 MCP（Model Context Protocol）服务端设计与扩展机制：**支持本地 AI（Claude Code / Cursor / Codex / 自定义 Agent）直接读写写作台，或将本地生成的整部剧情/章节一键上传到平台进行可视化查看与短剧分镜制片**。

---

## 一、核心设计原则

1. **独立可拓展接口架构（SPI 化）**：MCP 能力彻底从业务控制器解耦，收敛在 `com.nebula.scribe.mcp` 模块内，通过 `ScribeMcpToolProvider` 与 `ScribeMcpAccessGuard` 两个核心接口实现插件化扩展。后续新增工具域只需新增一个 `@Component implements ScribeMcpToolProvider`，自动注册到 MCP 协议层并同步出现在前台「MCP 接入」说明页。
2. **统一无状态端点**：`POST /scribe/mcp`（经网关 `/api/scribe/mcp`），采用官方 MCP Java SDK 2.0.0（Jackson 3）+ Spring MVC 薄 Transport，开启 `immediateExecution(true)` 确保 `UserContext` 在请求线程内可见；`GET /scribe/mcp` 按协议返回 `405 Allow: POST`。
3. **当前暂不区分细粒度权限，面向演进预留开关**：
   - `ScribeMcpController` 仅标注 `@SaCheckApiKey`（不限制 Scope），且默认 `nebula.scribe.mcp.enforce-scope=false`；
   - 凭平台有效 API Key（`apikey` 请求头）或登录态即可调用全量工具，数据按作者 `user_id` 严格隔离；
   - 每个工具均已声明预留的 `plannedScope`（`scribe:read` / `scribe:chapter:write` / `scribe:lore:write` / `scribe:drama:write`），未来需要区分权限时执行 `script/mysql/scribe_mcp.sql` 并将 `nebula.scribe.mcp.enforce-scope=true`（或替换 `ScribeMcpAccessGuard` Bean）即可生效。
4. **原生支持「本地 AI 生成 → 一键上传平台查看」**：内置 `upload_plot_package` 单事务剧情包导入工具与 `batch_upload_chapters` 批量章节上传工具，关系网/时间线/角色音色支持直接用中文名称或章节标题引用，服务端自动解析为数据库 ID 并返回平台预览路径。
5. **零删除 + 双防覆盖安全防线**：不暴露任何删除工具；`save_chapter` 强校验 `revision` 乐观锁；`save_episode_shots` 在已有镜头时默认拒绝静默覆盖（需显式 `overwrite=true`）；AI 生图/生视频逐镜回写提供 `append_shot_take` 非破坏性追加接口。

---

## 二、整体架构与扩展接口

```
本地 AI / MCP 客户端 ──POST /api/scribe/mcp (apikey)──▶ 网关 ──▶ ApiKeyAccessInterceptor (写入 UserContext)
  ──▶ ScribeMcpController ──▶ ScribeMcpTransport (JSON-RPC) ──▶ McpStatelessSyncServer (immediateExecution)
  ──▶ ScribeMcpToolRegistry ──▶ ScribeMcpAccessGuard (鉴权扩展接口)
  ──▶ 各领域 ScribeMcpToolProvider 实现 ──▶ 现有 Scribe Service (ScribeWorkGuard 归属隔离)

前台页面 (/mcp) ──GET /scribe/mcp/catalog──▶ ScribeMcpToolRegistry.buildCatalog()（与实际注册工具单一事实来源）
```

### 关键扩展接口

| 接口 / 组件 | 包路径 | 职责 |
|---|---|---|
| `ScribeMcpToolProvider` | `com.nebula.scribe.mcp.spi` | 工具扩展 SPI：定义分组元信息与 `provide(ScribeMcpToolContext)` 工具清单 |
| `ScribeMcpAccessGuard` | `com.nebula.scribe.mcp.spi` | 访问与权限扩展接口：默认由 `DefaultScribeMcpAccessGuard` 提供开关式实现 |
| `ScribeMcpToolRegistry` | `com.nebula.scribe.mcp.protocol` | 自动汇总全部 Provider、校验工具名唯一、装配 SDK 与生成 `/mcp/catalog` |
| `ScribeMcpPlotService` | `com.nebula.scribe.mcp.service` | 单事务剧情包整包上传、批量章节上传、单镜 Take 精准回写 |
| `ScribeMcpController` | `com.nebula.scribe.mcp.controller` | `POST /mcp` JSON-RPC、`GET /mcp` 405、`GET /mcp/catalog` 目录接口 |

### 如何扩展新 MCP 工具（3 步）

1. 在 `com.nebula.scribe.mcp.provider`（或新模块）新建 `@Component` 类实现 `ScribeMcpToolProvider`；
2. 在 `provide(ScribeMcpToolContext ctx)` 中用 `ScribeMcpInputSchema` 声明参数与处理回调；
3. 重启服务后，新工具自动进入 `tools/list` 并实时展示在前台「MCP 接入」页面，无需修改控制器或注册中心。

---

## 三、内置 4 大提供者与 31 个工具

1. **作品与章节写作（`WorkChapterMcpToolProvider`，9 个）**：
   `get_work_bible`、`list_works`、`get_toc`、`get_chapter`、`create_work`、`update_work`、`save_volume`、`create_chapter`、`save_chapter`
2. **本地 AI 剧情上传（`PlotUploadMcpToolProvider`，2 个）**：
   `upload_plot_package`、`batch_upload_chapters`
3. **设定、关系与时间线（`LoreTimelineMcpToolProvider`，7 个）**：
   `list_lore`、`get_lore`、`list_relations`、`list_timeline`、`save_lore`、`create_relation`、`save_timeline_event`
4. **短剧定妆、分镜与发行（`DramaStudioMcpToolProvider`，13 个）**：
   `get_episode_pack`、`list_casting_groups`、`list_episodes`、`get_distribution`、`save_style_bible`、`save_character_voice`、`save_casting_group`、`add_casting_images`、`save_episode`、`save_episode_shots`、`append_shot_take`、`save_distribution_config`、`save_episode_distribution`

---

## 四、客户端接入方式

### 1. Claude Code CLI

```bash
claude mcp add -s user --transport http nebula-scribe \
  https://你的域名/api/scribe/mcp \
  --header "apikey: AK-xxxx"
```

本地直连写作台服务开发调试时，地址可填 `http://localhost:8085/scribe/mcp`。

### 2. Cursor / Windsurf / Claude Desktop

```json
{
  "mcpServers": {
    "nebula-scribe": {
      "url": "https://你的域名/api/scribe/mcp",
      "headers": {
        "apikey": "AK-xxxx"
      }
    }
  }
}
```

### 3. 本地 AI 一键上传整部剧情示例（`upload_plot_package`）

```json
{
  "work": {
    "title": "霜降镇妖录",
    "genre": "古风悬疑",
    "audience": "male",
    "summary": "雨夜灭门遗孤持镇妖令重返长安，七日破局。",
    "protagonists": ["沈砚", "苏晚晴"],
    "tags": ["短剧", "反转", "探案"],
    "targetWordCount": 120000
  },
  "volumes": [
    {
      "title": "第一卷 · 长安霜降",
      "synopsis": "灭门真相初现",
      "chapters": [
        {
          "title": "第1章 雨夜来客",
          "synopsis": "沈砚在旧当铺拦截黑衣刺客，意外缴获半枚镇妖令。",
          "status": "drafting",
          "content": "霜降夜，长安城南雨落如注……"
        }
      ]
    }
  ],
  "lore": [
    { "kind": "character", "name": "沈砚", "summary": "城南捕快，暗查灭门旧案", "pinned": true },
    { "kind": "character", "name": "苏晚晴", "summary": "医馆掌柜，身怀秘术", "pinned": true },
    { "kind": "location", "name": "旧当铺", "summary": "城南雨巷暗桩" }
  ],
  "relations": [
    { "sourceName": "沈砚", "targetName": "苏晚晴", "label": "旧识互助", "category": "ally" }
  ],
  "timeline": [
    {
      "timeLabel": "第一夜 · 子时",
      "title": "当铺截杀",
      "track": "main",
      "chapterTitle": "第1章 雨夜来客",
      "loreNames": ["沈砚", "旧当铺"]
    }
  ]
}
```
