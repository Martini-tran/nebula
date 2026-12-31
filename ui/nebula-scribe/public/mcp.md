# Nebula Scribe MCP · AI Agent Auto-Connect Specification

> This document is designed to be read directly by AI coding/writing agents (Claude Code, OpenAI Codex CLI, Antigravity, Cursor, Windsurf, Cline, or any Streamable HTTP MCP client) to automatically configure and verify the **Nebula Scribe** MCP server.
>
> Public documentation page (human & browser UI): `https://scribe.orccode.com/mcp-guide`
> Machine-readable live tool catalog (no auth required): `https://scribe.orccode.com/api/scribe/mcp/catalog`

---

## 1. Connection Parameters

| Field | Value |
|---|---|
| **Server Name** | `nebula-scribe` |
| **Transport** | MCP Streamable HTTP (`POST`, `GET`, `DELETE`, JSON-RPC 2.0, stateless) |
| **Production Endpoint URL** | `https://scribe.orccode.com/api/scribe/mcp` |
| **Local Dev Endpoint URL** | `http://127.0.0.1:19000/scribe/mcp` (via Gateway) or `http://127.0.0.1:8085/scribe/mcp` (direct) |
| **Authentication Header** | `apikey: <USER_API_KEY>` (e.g. `AK-xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx`) |
| **Tool Catalog (Public, No Auth)** | `GET https://scribe.orccode.com/api/scribe/mcp/catalog` |
| **Data Isolation** | Strictly scoped to the authenticated author account bound to the `apikey` |

---

## 2. Step-by-Step Instructions for AI Agents

When a user asks you to connect to **Nebula Scribe MCP**:

1. **Check for API Key (`AK-...`)**:
   - If the user has NOT provided an `AK-...` API Key yet, ask them for it before writing config.
   - Tell them where to create one: sign in at `https://scribe.orccode.com/login`, open `/mcp` (**MCP 接入**), click **「新建密钥」**, and copy the generated `AK-...` key (shown once).
   - **Never** invent or reuse a placeholder key when finalizing a live connection.
2. **Write the client-specific MCP configuration** (see Section 3 below for your exact client format).
3. **Verify the connection**:
   - Reload/reconnect MCP servers or run the `curl` handshake check in Section 4.
   - Confirm `tools/list` returns **26 intent-level tools across 8 groups** and `list_works` succeeds with the user's account.
4. **Follow the Recommended Creative Workflow** (Section 5) when creating novels, casting images, storyboards, or short-drama episodes.

---

## 3. Client Configuration Templates

Replace `<YOUR_API_KEY>` with the user's real `AK-...` key.

### 3.1 Claude Code (CLI)

```bash
claude mcp add -s user --transport http nebula-scribe \
  https://scribe.orccode.com/api/scribe/mcp \
  --header "apikey: <YOUR_API_KEY>"
```

Or in `.mcp.json` (project root):

```json
{
  "mcpServers": {
    "nebula-scribe": {
      "type": "http",
      "url": "https://scribe.orccode.com/api/scribe/mcp",
      "headers": {
        "apikey": "<YOUR_API_KEY>"
      }
    }
  }
}
```

### 3.2 OpenAI Codex CLI (`~/.codex/config.toml`)

```toml
[mcp_servers.nebula-scribe]
url = "https://scribe.orccode.com/api/scribe/mcp"
http_headers = { apikey = "<YOUR_API_KEY>" }
```

### 3.3 Antigravity (`~/.gemini/config/mcp_config.json`)

```json
{
  "mcpServers": {
    "nebula-scribe": {
      "serverUrl": "https://scribe.orccode.com/api/scribe/mcp",
      "headers": {
        "apikey": "<YOUR_API_KEY>"
      }
    }
  }
}
```

### 3.4 Cursor / Windsurf / Generic Streamable HTTP JSON

```json
{
  "mcpServers": {
    "nebula-scribe": {
      "url": "https://scribe.orccode.com/api/scribe/mcp",
      "headers": {
        "apikey": "<YOUR_API_KEY>"
      }
    }
  }
}
```

---

## 4. Connectivity Self-Check (`curl` JSON-RPC 2.0)

### 4.1 Fetch Public Catalog (No Auth Required)

```bash
curl -sS https://scribe.orccode.com/api/scribe/mcp/catalog
```

### 4.2 MCP Initialize Handshake (Requires `apikey`)

```bash
curl -sS -X POST https://scribe.orccode.com/api/scribe/mcp \
  -H "Content-Type: application/json" \
  -H "Accept: application/json, text/event-stream" \
  -H "apikey: <YOUR_API_KEY>" \
  -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"auto-connect-check","version":"1.0.0"}}}'
```

### 4.3 List Available MCP Tools (Expect 26 Intent-Level Tools)

```bash
curl -sS -X POST https://scribe.orccode.com/api/scribe/mcp \
  -H "Content-Type: application/json" \
  -H "Accept: application/json, text/event-stream" \
  -H "apikey: <YOUR_API_KEY>" \
  -d '{"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}'
```

---

## 5. Capability Overview (8 Groups · 26 Intent-Level Tools)

For exact JSON Schemas of every tool parameter, query `GET https://scribe.orccode.com/api/scribe/mcp/catalog`.

1. **灵感池与构思孵化 (`ideas` · 2 Tools)**
   - `query_ideas` (filter by `workId`, `standalone=true`, `maturity`, `kind`, `status`, `keyword`, or fetch single `ideaId`), `save_idea` (`action`: `save` / `append_note` / `advance` / `nudge` / `merge` / `record_promotion`; supports work-independent brainstorms from 0 to 1)
2. **作品与章节写作 (`writing` · 5 Tools)**
   - `list_works`, `get_work_bible` (supports `sections` filtering, e.g. `["toc"]`), `get_chapter` (1-indexed `paragraphs` + optimistic lock `revision`), `save_work` (create/update work & volumes), `save_chapter` (create single, optimistic-lock save, or batch upload `chapters[]`)
3. **剧情一键上传 (`plot_upload` · 1 Tool)**
   - `upload_plot_package` (create/update full work + volumes + chapters + lore + relations + timeline in one transaction)
4. **四层小说记忆系统 (`memory` · 3 Tools)**
   - `get_writing_context` (L0 style + L1 chapter summaries + L2 active foreshadowing & entity states + L3 recall), `search_work_memory` (supports `reindex=true` to rebuild Milvus vectors), `save_work_memory` (batch-save L0 `writingStyle`, L1 `chapterMemory`, L2 `foreshadowings` & `entityStates` in one call)
5. **设定、人物关系与时间线 (`world` · 2 Tools)**
   - `query_world_data` (`type`: `lore` / `relations` / `timeline`), `save_world_data` (`type`: `lore` / `relation` / `timeline_event`)
6. **视觉定妆、分镜与剧集发行 (`drama` · 6 Tools)**
   - `get_drama_context` (episodes + distribution overview when `episodeId` omitted; full episode pack + **`includePreview=true`** multimodal JPEG thumbnails when `episodeId` provided), `list_casting_groups` (supports **`includePreview=true`**), `save_casting` (`action`: `style_bible` / `voice` / `group` / `add_images` / `set_primary_image`), `save_episode` (episode skeleton, guarded full-episode `shots` with `overwrite=true`, or single-shot `imagePrompt`/`videoPrompt`/`videoConfig` update), **`save_shot_media`** (upload/archive MinIO media & append Take, or `action="select_take"` to switch main Take), `save_distribution` (work-level or episode-level distribution)
7. **提示词库与站内 AI 生图 (`image_prompt` · 5 Tools)**
   - `get_prompt_templates` (list/filter templates, render single `promptCode`, or `includeCapability=true`), `manage_prompt_template` (`action`: `save` / `feedback` / `optimize`), `generate_casting_image`, `generate_storyboard_keyframe`, `generate_image` (general images / 9:16 episode covers only)
8. **制片技能管理 (`skills` · 2 Tools · 共享表 `ai_skill`)**
   - **`get_skills`** (list or get single `skillCode` with optional `includeSkillMd=true`), **`manage_skill`** (`action`: `save` / `delete`, scoped strictly to `SCRIBE_*` prefix)

### 5.1 Native MCP Prompts (`prompts/list` & `prompts/get`, 12 Built-in + DB Overrides)

Shared `ai_prompt` (`scribe.*`) templates are automatically registered as native MCP slash prompts (live-rendered via `{{var}}`):

- `scribe.image.casting.character` / `scribe.image.casting.location` / `scribe.image.casting.item` — Short-drama visual casting prompts
- `scribe.image.storyboard.keyframe` / `scribe.image.episode.cover` — Storyboard keyframe & 9:16 cover prompts
- `scribe.video.i2v.cinematic` / `scribe.video.i2v.dialogue` / `scribe.video.i2v.transition` — Image-to-video motion-decoupled prompts (Kling / Seedance / Gemini Omni)
- `scribe.storyboard.split` — Short-drama director storyboard splitting workflow
- `scribe.review.consistency` — Anti-retcon consistency & multimodal visual review workflow
- `scribe.writing.system` / `scribe.memory.extract` — Novel writing & L1/L2 memory extraction prompts

### 5.2 Native Read-Only MCP Resources (`resources/list`, `resources/templates/list`, `resources/read`)

- `scribe://capabilities` (`application/json`) — Live AI image generation status, multimodal preview specs, and closed-loop review instructions
- `scribe://prompts` (`application/json`) — Live catalog of all `scribe.*` templates from `ai_prompt`
- `scribe://prompts/{promptCode}` (`text/markdown`) — Single prompt template body & variable table
- `scribe://works/{workId}/bible` (`application/json`) — Read-only work bible (work metadata, volumes, chapters, style bible, pinned lore, character voices)
- `scribe://skills` (`application/json`) — Live list of enabled `SCRIBE_*` production skills from shared `ai_skill`
- `scribe://skills/{skillCode}` (`text/markdown`) — Live standard `SKILL.md` document for a production skill

### 5.3 Multimodal Visual Review Loop (`includePreview=true`)

- **Inspect storyboard Takes**: Call `get_drama_context(workId, episodeId, shotId, includePreview=true, allTakes=true)` to receive compressed JPEG thumbnails (`maxEdge=512`, up to 12 images) as native MCP `ImageContent` paired with caption `TextContent` (`shotId`, `takeId`, `takeIndex`, `selected`), then call `save_shot_media(action="select_take", ...)` to pick the best Take.
- **Inspect casting images**: Call `list_casting_groups(workId, groupId, includePreview=true)` to visually inspect casting photos, then call `save_casting(action="set_primary_image", ...)` to set the best anchor photo.

---

## 6. Uploading Storyboard Images & Videos via MCP

Nebula Scribe supports **two** streamlined ways for AI agents to upload storyboard keyframes (JPEG/PNG/WebP/GIF) and generated video clips (MP4/WebM/MOV) into permanent MinIO object storage (`https://s3.orccode.com/public/scribe/...`):

1. **Via MCP Tool `save_shot_media` (Images & Short Clips ≤ 15MB, or Archiving Expiring External URLs)**:
   - Pass `imageBase64` or `videoBase64` (raw Base64 or DataURI, ≤ 15MB) directly in MCP arguments, **or** pass an expiring external `imageUrl` / `videoUrl` (e.g. from Kling / Runway / Jimeng / Seedance) with `persistToStorage: true` (default) to permanently archive it into MinIO.
   - When `episodeId` and `shotId` are provided, the uploaded media is automatically appended as the selected Take and advances the shot status (`keyframe_ready` or `video_ready`). If uploading a video without a separate `imageUrl`, the shot's existing keyframe is automatically inherited as the video poster.
2. **Via HTTP Multipart Streaming Upload (Large Local Videos 15MB–100MB, Zero Context Overhead)**:
   - Uses the **exact same `apikey: <YOUR_API_KEY>` header** as MCP.
   - **One-shot upload + bind to shot Take**:
     ```bash
     curl -sS -X POST "https://scribe.orccode.com/api/scribe/media/works/<WORK_ID>/episodes/<EPISODE_ID>/shots/<SHOT_ID>/takes/upload" \
       -H "apikey: <YOUR_API_KEY>" \
       -F "file=@shot01.mp4" \
       -F "label=Take 02 · Kling 2.1" \
       -F "model=Kling 2.1" \
       -F "select=true"
     ```
   - **Standalone upload (returns permanent URL only)**:
     ```bash
     curl -sS -X POST "https://scribe.orccode.com/api/scribe/media/upload" \
       -H "apikey: <YOUR_API_KEY>" \
       -F "file=@shot01.mp4" \
       -F "workId=<WORK_ID>" \
       -F "category=video"
     ```

---

## 7. Recommended Novel-to-Short-Drama Workflow

1. **Before writing**: Call `get_work_bible` + `get_writing_context` to load world-building, style bible, and recent L1/L2 memory.
2. **Drafting / Importing**: Use `upload_plot_package` for bulk import, or `save_work` → `save_chapter`, then persist L0/L1/L2 memory in a single call with `save_work_memory`.
3. **Visual Casting (Consistency Anchor)**:
   - Call `get_prompt_templates(includeCapability=true)` (`scribe.image.casting.character` / `location` / `item`).
   - Call `save_casting(action="style_bible")` + `save_casting(action="group")`, then `generate_casting_image` (generate `front` primary anchor first, then `side`/`full_body` referencing the primary image for facial/costume consistency).
4. **Storyboard & Keyframes**:
   - Call `save_episode` (skeleton + `shots`, binding `characterBindings` and `locationGroupId` to casting groups).
   - Call `generate_storyboard_keyframe` sequentially per shot (`useBoundReferences: true` automatically pulls up to 3 bound casting primary images for `i2i` consistency and writes the result directly into `takes`).
   - Avoid firing multiple concurrent `generate_storyboard_keyframe` calls simultaneously to prevent upstream rate/connection resets.

---

## 8. Studio-Grade Short-Drama Production Skills (Public SOPs)

AI agents producing short-drama videos with Nebula Scribe should read and follow these modular production SOPs (enforcing **G1~G4 Quality Gates**, motion-decoupled I2V prompting, multimodal `includePreview=true` QC, and Prompt Workshop feedback loops):

- [Master Pipeline & Quality Gates (`scribe-drama-pipeline`)](https://scribe.orccode.com/skills/scribe-drama-pipeline.md)
- [Stage 0 · Visual Casting & Style Bible (`scribe-casting-director`)](https://scribe.orccode.com/skills/scribe-casting-director.md)
- [Stage 1 · Short-Drama Storyboard Splitting (`scribe-storyboard-director`)](https://scribe.orccode.com/skills/scribe-storyboard-director.md)
- [Stage 2 · Keyframe Production & Multimodal QC (`scribe-keyframe-qc`)](https://scribe.orccode.com/skills/scribe-keyframe-qc.md)
- [Stage 3–4 · Image-to-Video Motion & Anti-Artifact SOP (`scribe-i2v-motion-director`)](https://scribe.orccode.com/skills/scribe-i2v-motion-director.md)
