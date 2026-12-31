package com.nebula.scribe.mcp.protocol;

import com.nebula.scribe.mcp.vo.ScribeMcpCatalogVO;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 写作台 MCP 公开接入文档动态渲染器（单一事实来源）
 * 1. 基于实时 {@link ScribeMcpCatalogVO} 动态生成 {@code mcp.md} 与 {@code llms.txt}
 * 2. 彻底消除静态文档中工具数量、分组清单、Prompts 与 Resources 数量过期不一致的问题
 *
 * @date: 2026-12-31 17:20:00
 * @author xiangqian
 */
@Component
public class ScribeMcpDocsRenderer {

    /**
     * 默认生产站点基础地址（请求未携带 Host/Forwarded 头时回退）
     */
    private static final String DEFAULT_BASE_URL = "https://scribe.orccode.com";

    /**
     * 动态渲染供 AI Agent 自动读取的 {@code mcp.md} 接入规范
     *
     * @param catalog 实时能力目录快照
     * @param baseUrl 当前对外访问的基础域名（如 {@code https://scribe.orccode.com}）
     * @return UTF-8 Markdown 文档正文
     */
    public String renderMcpMd(ScribeMcpCatalogVO catalog, String baseUrl) {
        String origin = normalizeBaseUrl(baseUrl);
        String profile = StringUtils.hasText(catalog.getProfile()) ? catalog.getProfile() : "full";
        String profileSuffix = "full".equals(profile) ? "" : "?profile=" + profile;
        String endpointUrl = origin + "/api/scribe/mcp" + profileSuffix;
        String catalogUrl = origin + "/api/scribe/mcp/catalog" + profileSuffix;
        List<ScribeMcpCatalogVO.ToolGroupItem> groups = catalog.getGroups() == null ? List.of() : catalog.getGroups();
        List<ScribeMcpCatalogVO.PromptMetaItem> prompts = catalog.getPrompts() == null ? List.of() : catalog.getPrompts();
        List<ScribeMcpCatalogVO.ResourceMetaItem> resources = catalog.getResources() == null ? List.of() : catalog.getResources();

        int groupCount = groups.size();
        int toolCount = catalog.getTotalTools();
        int promptCount = catalog.getTotalPrompts() > 0 ? catalog.getTotalPrompts() : prompts.size();
        int resourceCount = catalog.getTotalResources() > 0 ? catalog.getTotalResources() : resources.size();

        StringBuilder sb = new StringBuilder(6144);
        sb.append("# Nebula Scribe MCP · AI Agent Auto-Connect Specification\n\n");
        sb.append("> This document is dynamically generated from the live **Nebula Scribe** MCP registry so AI agents (Claude Code, OpenAI Codex CLI, Antigravity, Cursor, Windsurf, Cline, or any Streamable HTTP MCP client) always see the exact current toolset.\n");
        sb.append(">\n");
        sb.append("> Public documentation page (human & browser UI): `").append(origin).append("/mcp-guide`\n");
        sb.append("> Machine-readable live tool catalog (no auth required): `").append(origin).append("/api/scribe/mcp/catalog`\n\n");

        sb.append("---\n\n");
        sb.append("## 1. Connection Parameters\n\n");
        sb.append("| Field | Value |\n");
        sb.append("|---|---|\n");
        sb.append("| **Server Name** | `").append(catalog.getServerName()).append("` |\n");
        sb.append("| **Transport** | MCP Streamable HTTP (`POST`, `GET`, `DELETE`, JSON-RPC 2.0, stateless) |\n");
        sb.append("| **Production Endpoint URL** | `").append(endpointUrl).append("` |\n");
        sb.append("| **Profile Options (Token-Saving)** | `?profile=full` (default), `?profile=writing` (novel & ideas only), `?profile=drama` (short-drama production) |\n");
        sb.append("| **Local Dev Endpoint URL** | `http://127.0.0.1:19000/scribe/mcp").append(profileSuffix).append("` (via Gateway) or `http://127.0.0.1:8085/scribe/mcp").append(profileSuffix).append("` (direct) |\n");
        sb.append("| **Authentication Header** | `apikey: <USER_API_KEY>` (e.g. `AK-xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx`) |\n");
        sb.append("| **Tool Catalog (Public, No Auth)** | `GET ").append(catalogUrl).append("` |\n");
        sb.append("| **Live Capability Summary** | **").append(groupCount).append(" Groups · ").append(toolCount)
                .append(" Tools · ").append(promptCount).append(" Prompts · ").append(resourceCount).append(" Resources** |\n");
        sb.append("| **Data Isolation** | Strictly scoped to the authenticated author account bound to the `apikey` |\n\n");

        sb.append("---\n\n");
        sb.append("## 2. Step-by-Step Instructions for AI Agents\n\n");
        sb.append("When a user asks you to connect to **Nebula Scribe MCP**:\n\n");
        sb.append("1. **Check for API Key (`AK-...`)**:\n");
        sb.append("   - If the user has NOT provided an `AK-...` API Key yet, ask them for it before writing config.\n");
        sb.append("   - Tell them where to create one: sign in at `").append(origin)
                .append("/login`, open `/mcp` (**MCP 接入**), click **「新建密钥」**, and copy the generated `AK-...` key (shown once).\n");
        sb.append("   - **Never** invent or reuse a placeholder key when finalizing a live connection.\n");
        sb.append("2. **Write the client-specific MCP configuration** (see Section 3 below).\n");
        sb.append("3. **Verify the connection**:\n");
        sb.append("   - Reload/reconnect MCP servers or run the `curl` handshake check in Section 4.\n");
        sb.append("   - Confirm `tools/list` returns **").append(toolCount).append(" intent-level tools across ")
                .append(groupCount).append(" groups** and `list_works` or `query_ideas` succeeds with the user's account.\n\n");

        sb.append("---\n\n");
        sb.append("## 3. Client Configuration Templates\n\n");
        sb.append("Replace `<YOUR_API_KEY>` with the user's real `AK-...` key.\n\n");

        sb.append("### 3.1 Claude Code (CLI)\n\n```bash\n");
        sb.append("claude mcp add -s user --transport http nebula-scribe \\\n  \"").append(endpointUrl)
                .append("\" \\\n  --header \"apikey: <YOUR_API_KEY>\"\n```\n\n");

        sb.append("### 3.2 OpenAI Codex CLI (`~/.codex/config.toml`)\n\n```toml\n");
        sb.append("[mcp_servers.nebula-scribe]\nurl = \"").append(endpointUrl)
                .append("\"\nhttp_headers = { apikey = \"<YOUR_API_KEY>\" }\n```\n\n");

        sb.append("### 3.3 Antigravity (`~/.gemini/config/mcp_config.json`)\n\n```json\n{\n  \"mcpServers\": {\n    \"nebula-scribe\": {\n      \"serverUrl\": \"")
                .append(endpointUrl).append("\",\n      \"headers\": {\n        \"apikey\": \"<YOUR_API_KEY>\"\n      }\n    }\n  }\n}\n```\n\n");

        sb.append("### 3.4 Cursor / Windsurf / Generic Streamable HTTP JSON\n\n```json\n{\n  \"mcpServers\": {\n    \"nebula-scribe\": {\n      \"url\": \"")
                .append(endpointUrl).append("\",\n      \"headers\": {\n        \"apikey\": \"<YOUR_API_KEY>\"\n      }\n    }\n  }\n}\n```\n\n");

        sb.append("---\n\n");
        sb.append("## 4. Connectivity Self-Check (`curl` JSON-RPC 2.0)\n\n");
        sb.append("```bash\n# 1. Fetch Public Catalog (No Auth Required)\ncurl -sS ").append(origin)
                .append("/api/scribe/mcp/catalog\n\n");
        sb.append("# 2. MCP Initialize Handshake\ncurl -sS -X POST ").append(origin)
                .append("/api/scribe/mcp \\\n  -H \"Content-Type: application/json\" \\\n  -H \"Accept: application/json, text/event-stream\" \\\n  -H \"apikey: <YOUR_API_KEY>\" \\\n  -d '{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-03-26\",\"capabilities\":{},\"clientInfo\":{\"name\":\"auto-connect-check\",\"version\":\"1.0.0\"}}}'\n\n");
        sb.append("# 3. List Available MCP Tools (Expect ").append(toolCount).append(" Tools)\ncurl -sS -X POST ").append(origin)
                .append("/api/scribe/mcp \\\n  -H \"Content-Type: application/json\" \\\n  -H \"Accept: application/json, text/event-stream\" \\\n  -H \"apikey: <YOUR_API_KEY>\" \\\n  -d '{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\",\"params\":{}}'\n```\n\n");

        sb.append("---\n\n");
        sb.append("## 5. Live Capability Overview (").append(groupCount).append(" Groups · ")
                .append(toolCount).append(" Intent-Level Tools)\n\n");
        sb.append("For exact JSON Schemas of every tool parameter, query `GET ").append(origin).append("/api/scribe/mcp/catalog`.\n\n");

        for (int i = 0; i < groups.size(); i++) {
            ScribeMcpCatalogVO.ToolGroupItem g = groups.get(i);
            List<ScribeMcpCatalogVO.ToolMetaItem> tools = g.getTools() == null ? List.of() : g.getTools();
            String toolNames = tools.stream()
                    .map(t -> "`" + t.getName() + "`")
                    .collect(Collectors.joining(", "));
            sb.append(i + 1).append(". **").append(g.getGroupName()).append("** (`").append(g.getGroupId())
                    .append("` · ").append(tools.size()).append(" Tools)\n");
            if (StringUtils.hasText(g.getDescription())) {
                sb.append("   - ").append(g.getDescription()).append("\n");
            }
            sb.append("   - Tools: ").append(toolNames).append("\n");
        }

        if (!prompts.isEmpty()) {
            sb.append("\n### 5.1 Native MCP Prompts (`prompts/list` & `prompts/get`, ").append(promptCount).append(" Active)\n\n");
            for (ScribeMcpCatalogVO.PromptMetaItem p : prompts) {
                sb.append("- `").append(p.getName()).append("`");
                if (StringUtils.hasText(p.getTitle())) {
                    sb.append(" — ").append(p.getTitle());
                }
                sb.append("\n");
            }
        }

        if (!resources.isEmpty()) {
            sb.append("\n### 5.2 Native Read-Only MCP Resources (`resources/list`, ").append(resourceCount).append(" Active)\n\n");
            for (ScribeMcpCatalogVO.ResourceMetaItem r : resources) {
                sb.append("- `").append(r.getUri()).append("` (`").append(r.getMimeType()).append("`)");
                if (StringUtils.hasText(r.getDescription())) {
                    sb.append(" — ").append(r.getDescription());
                }
                sb.append("\n");
            }
        }

        sb.append("\n---\n\n");
        sb.append("## 6. Uploading Storyboard Images & Videos via MCP\n\n");
        sb.append("1. **Via MCP Tool `save_shot_media`** (Images & Short Clips ≤ 15MB, or Archiving Expiring External URLs to MinIO).\n");
        sb.append("2. **Via HTTP Multipart Streaming Upload** (Large Local Videos 15MB–100MB, using the same `apikey` header):\n\n```bash\n");
        sb.append("curl -sS -X POST \"").append(origin)
                .append("/api/scribe/media/works/<WORK_ID>/episodes/<EPISODE_ID>/shots/<SHOT_ID>/takes/upload\" \\\n  -H \"apikey: <YOUR_API_KEY>\" \\\n  -F \"file=@shot01.mp4\" \\\n  -F \"label=Take 02\" \\\n  -F \"select=true\"\n```\n\n");

        sb.append("---\n\n");
        sb.append("## 7. Studio-Grade Short-Drama Production Skills (Public SOPs)\n\n");
        sb.append("- [Master Pipeline & Quality Gates (`scribe-drama-pipeline`)](").append(origin).append("/skills/scribe-drama-pipeline.md)\n");
        sb.append("- [Stage 0 · Visual Casting & Style Bible (`scribe-casting-director`)](").append(origin).append("/skills/scribe-casting-director.md)\n");
        sb.append("- [Stage 1 · Short-Drama Storyboard Splitting (`scribe-storyboard-director`)](").append(origin).append("/skills/scribe-storyboard-director.md)\n");
        sb.append("- [Stage 2 · Keyframe Production & Multimodal QC (`scribe-keyframe-qc`)](").append(origin).append("/skills/scribe-keyframe-qc.md)\n");
        sb.append("- [Stage 3–4 · Image-to-Video Motion & Anti-Artifact SOP (`scribe-i2v-motion-director`)](").append(origin).append("/skills/scribe-i2v-motion-director.md)\n");
        return sb.toString();
    }

    /**
     * 动态渲染站点根目录的 {@code llms.txt} 导航文档
     *
     * @param catalog 实时能力目录快照
     * @param baseUrl 当前对外访问的基础域名
     * @return UTF-8 纯文本 llms.txt 内容
     */
    public String renderLlmsTxt(ScribeMcpCatalogVO catalog, String baseUrl) {
        String origin = normalizeBaseUrl(baseUrl);
        int groupCount = catalog.getGroups() == null ? 0 : catalog.getGroups().size();
        int toolCount = catalog.getTotalTools();
        int promptCount = catalog.getTotalPrompts();
        int resourceCount = catalog.getTotalResources();

        return "# Nebula Scribe\n\n"
                + "> 长篇小说写作台 & 短剧编导 AI 创作工作台（支持 MCP Streamable HTTP 接入，当前实时暴露 "
                + groupCount + " 组 " + toolCount + " 个意图级工具、"
                + promptCount + " 套 MCP 原生 Prompts、"
                + resourceCount + " 个只读 Resources，涵盖灵感池孵化、小说写作与四层记忆、提示词工坊、`ai_skill` 制片技能管理以及 `includePreview=true` 多模态审图选主图闭环）。\n\n"
                + "## MCP Auto-Connect Resources (No Authentication Required)\n\n"
                + "- [MCP Auto-Connect Specification (Markdown)](" + origin + "/mcp.md): Live machine-readable instructions for AI agents (Claude Code, Codex CLI, Antigravity, Cursor) to connect automatically.\n"
                + "- [MCP Interactive Setup Guide (Web UI)](" + origin + "/mcp-guide): Public zero-login documentation page with client config snippets and live tool catalog.\n"
                + "- [MCP Live Tool Catalog (JSON API)](" + origin + "/api/scribe/mcp/catalog): Live JSON metadata for all "
                + groupCount + " groups, " + toolCount + " tools, " + promptCount + " native Prompts (`ai_prompt`), and "
                + resourceCount + " read-only Resources (`ai_skill` / `ai_prompt`).\n\n"
                + "## Short-Drama Video Production Skills (Public Agent SOPs)\n\n"
                + "- [scribe-drama-pipeline](" + origin + "/skills/scribe-drama-pipeline.md): End-to-end 6-stage short-drama production pipeline & G1–G4 quality gates.\n"
                + "- [scribe-casting-director](" + origin + "/skills/scribe-casting-director.md): Style Bible, anchor-first i2i character casting, empty-scene casting, and G1 lock checklist.\n"
                + "- [scribe-storyboard-director](" + origin + "/skills/scribe-storyboard-director.md): 3-second hook, single-action shot pacing, dialogue speed formula, and continuity tagging.\n"
                + "- [scribe-keyframe-qc](" + origin + "/skills/scribe-keyframe-qc.md): Keyframe generation, 6-point multimodal `includePreview=true` inspection, Take selection, and Prompt Workshop feedback loop.\n"
                + "- [scribe-i2v-motion-director](" + origin + "/skills/scribe-i2v-motion-director.md): Motion-decoupled I2V prompt formula, safe dialogue camera moves, Kling/Seedance/Gemini Omni tuning, artifact repair matrix, and MinIO archiving.\n\n"
                + "## Quick Summary for Agents\n\n"
                + "- **MCP Endpoint**: `" + origin + "/api/scribe/mcp`\n"
                + "- **Transport**: Streamable HTTP (`POST / GET / DELETE`, stateless JSON-RPC 2.0)\n"
                + "- **Auth Header**: `apikey: AK-...` (user obtains key after login at `" + origin + "/mcp`)\n";
    }

    /**
     * 规范化基础访问地址，去掉尾部斜杠
     *
     * @param baseUrl 原始地址
     * @return 规范化后的 URL
     */
    private String normalizeBaseUrl(String baseUrl) {
        if (!StringUtils.hasText(baseUrl)) {
            return DEFAULT_BASE_URL;
        }
        String trimmed = baseUrl.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }
}
