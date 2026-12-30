package com.nebula.scribe.service.impl;

import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.ScribeSkillSaveRequest;
import com.nebula.scribe.entity.ScribeAiSkill;
import com.nebula.scribe.mapper.ScribeAiSkillMapper;
import com.nebula.scribe.mcp.protocol.DefaultScribeMcpAccessGuard;
import com.nebula.scribe.mcp.protocol.ScribeMcpConfig;
import com.nebula.scribe.mcp.protocol.ScribeMcpToolRegistry;
import com.nebula.scribe.mcp.protocol.ScribeMcpTransport;
import com.nebula.scribe.mcp.provider.SkillMcpToolProvider;
import com.nebula.scribe.mcp.spi.ScribeMcpAccessGuard;
import com.nebula.scribe.mcp.spi.ScribeMcpToolContext;
import com.nebula.scribe.vo.ScribeSkillVO;
import io.modelcontextprotocol.server.McpStatelessSyncServer;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 写作台共享制片技能服务单元测试
 * 1. 验证 5 套内置短剧制片规范与共享表 {@code ai_skill} 合并覆盖及 {@code SCRIBE_*} 写前缀保护
 * 2. 验证按短目录名（slug）反查、启停状态切换及标准 {@code SKILL.md} YAML frontmatter 导出
 *
 * @date: 2026-12-28 12:08:00
 * @author xiangqian
 */
class ScribeSkillServiceImplTest {

    private ScribeAiSkillMapper skillMapper;
    private ScribeSkillServiceImpl service;
    private final List<ScribeAiSkill> store = new ArrayList<>();
    private final AtomicLong idSeq = new AtomicLong(10L);

    /**
     * 初始化内存态 Mock 技能表存储
     */
    @BeforeEach
    void setUp() {
        skillMapper = mock(ScribeAiSkillMapper.class);
        when(skillMapper.selectList(any())).thenAnswer(inv -> new ArrayList<>(store));
        when(skillMapper.selectOne(any())).thenAnswer(inv -> store.isEmpty() ? null : store.getLast());
        when(skillMapper.insert(any(ScribeAiSkill.class))).thenAnswer(inv -> {
            ScribeAiSkill row = inv.getArgument(0);
            row.setId(idSeq.incrementAndGet());
            store.add(row);
            return 1;
        });
        when(skillMapper.updateById(any(ScribeAiSkill.class))).thenReturn(1);
        when(skillMapper.deleteById(any(java.io.Serializable.class))).thenAnswer(inv -> {
            Object id = inv.getArgument(0);
            return store.removeIf(s -> id.equals(s.getId())) ? 1 : 0;
        });
        service = new ScribeSkillServiceImpl(skillMapper);
    }

    /**
     * 验证内置 5 套制片技能列表与标准 SKILL.md 导出
     */
    @Test
    @SuppressWarnings("unchecked")
    void listAndExportBuiltinShortDramaSkills() {
        Map<String, Object> res = service.listSkills(null, null, null, false);
        List<ScribeSkillVO> items = (List<ScribeSkillVO>) res.get("items");
        assertEquals(5, items.size());
        assertEquals("SCRIBE_DRAMA_PIPELINE", items.getFirst().getSkillCode());

        String md = service.exportSkillMd("scribe-i2v-motion-director.md");
        assertTrue(md.startsWith("---\nname: scribe-i2v-motion-director\n"));
        assertTrue(md.contains("动静分离"));
    }

    /**
     * 验证新建/保存 SCRIBE_* 技能同步入库，并拒绝越权写入非 SCRIBE_ 前缀技能
     */
    @Test
    void saveWritesToSharedTableAndBlocksNonScribePrefix() {
        ScribeSkillSaveRequest req = new ScribeSkillSaveRequest();
        req.setSkillCode("SCRIBE_AUDIO_MIXING");
        req.setName("短剧配音与混音规范");
        req.setDescription("规范配音语速与 BGM 压低");
        req.setInstructions("## 配音规范\n1. 人声 -14 LUFS");
        req.setTriggerType("MANUAL");
        req.setToolCodes(List.of("get_episode_pack"));

        ScribeSkillVO saved = service.save(req);
        assertEquals("database", saved.getSource());
        assertEquals("scribe-audio-mixing", saved.getSlug());
        assertEquals(1, store.size());

        ScribeSkillVO toggled = service.toggleStatus("SCRIBE_AUDIO_MIXING", 0);
        assertEquals(0, toggled.getStatus());

        ScribeSkillSaveRequest badReq = new ScribeSkillSaveRequest();
        badReq.setSkillCode("TECH_BLOG_WRITING");
        badReq.setName("越权修改后台博客技能");
        badReq.setInstructions("bad");
        assertThrows(BizException.class, () -> service.save(badReq));
    }

    /**
     * 验证平台其它模块技能在全量视图下以只读（editable=false）展示
     */
    @Test
    @SuppressWarnings("unchecked")
    void managerSkillAppearsReadOnlyWhenIncludeAll() {
        ScribeAiSkill blogSkill = new ScribeAiSkill();
        blogSkill.setId(1L);
        blogSkill.setSkillCode("TECH_BLOG_WRITING");
        blogSkill.setName("技术博客写作规范");
        blogSkill.setInstructions("## 博客规范");
        blogSkill.setTriggerType("MANUAL");
        blogSkill.setStatus(1);
        blogSkill.setSortNo(1);
        store.add(blogSkill);

        Map<String, Object> res = service.listSkills(null, null, null, true);
        List<ScribeSkillVO> items = (List<ScribeSkillVO>) res.get("items");
        ScribeSkillVO found = items.stream()
                .filter(i -> "TECH_BLOG_WRITING".equals(i.getSkillCode()))
                .findFirst()
                .orElseThrow();
        assertFalse(found.getEditable());
    }

    /**
     * 验证 MCP 工具全链路增删改查（list_skills / get_skill / save_skill 局部更新 / delete_skill 及前缀保护）
     */
    @Test
    void mcpSkillToolsSupportCreateUpdateDeleteAndGuardPrefix() throws Exception {
        JsonMapper mapper = JsonMapper.builder().build();
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        ScribeMcpAccessGuard guard = new DefaultScribeMcpAccessGuard(false);
        ScribeMcpToolContext ctx = new ScribeMcpToolContext(mapper, validator, guard);
        ScribeMcpToolRegistry registry = new ScribeMcpToolRegistry(
                List.of(new SkillMcpToolProvider(service)), ctx, guard);
        ScribeMcpConfig config = new ScribeMcpConfig();
        ScribeMcpTransport transport = config.scribeMcpTransport();
        McpStatelessSyncServer server = config.scribeMcpServer(transport, registry);
        try {
            // 1. 新增自定义 SCRIBE_* 技能
            ResponseEntity<String> createResp = transport.handle("""
                    {"jsonrpc":"2.0","id":1,"method":"tools/call","params":{
                      "name":"manage_skill",
                      "arguments":{
                        "action":"save",
                        "skillCode":"SCRIBE_SUBTITLE_STYLE",
                        "name":"短剧字幕排版规范",
                        "description":"规范竖屏短剧花字与字幕安全区",
                        "instructions":"# 字幕规范\\n底部 18% 安全区",
                        "triggerType":"MANUAL",
                        "toolCodes":["get_drama_context"]
                      }
                    }}
                    """);
            assertEquals(HttpStatus.OK, createResp.getStatusCode());
            JsonNode createRes = mapper.readTree(createResp.getBody()).at("/result");
            assertFalse(createRes.path("isError").asBoolean());
            assertEquals(1, store.size());

            // 2. 局部修改：仅改 status=0，保留原 name 和 instructions
            ResponseEntity<String> patchResp = transport.handle("""
                    {"jsonrpc":"2.0","id":2,"method":"tools/call","params":{
                      "name":"manage_skill",
                      "arguments":{"action":"save","skillCode":"SCRIBE_SUBTITLE_STYLE","status":0}
                    }}
                    """);
            JsonNode patchPayload = mapper.readTree(
                    mapper.readTree(patchResp.getBody()).at("/result/content/0/text").asString());
            assertEquals(0, patchPayload.path("status").asInt());
            assertEquals("短剧字幕排版规范", patchPayload.path("name").asString());

            // 3. 查询详情并附带 SKILL.md
            ResponseEntity<String> getResp = transport.handle("""
                    {"jsonrpc":"2.0","id":3,"method":"tools/call","params":{
                      "name":"get_skills",
                      "arguments":{"skillCode":"scribe-subtitle-style","includeSkillMd":true}
                    }}
                    """);
            JsonNode getPayload = mapper.readTree(
                    mapper.readTree(getResp.getBody()).at("/result/content/0/text").asString());
            assertTrue(getPayload.path("skillMd").asString().contains("name: scribe-subtitle-style"));

            // 4. 删除该自定义技能
            ResponseEntity<String> delResp = transport.handle("""
                    {"jsonrpc":"2.0","id":4,"method":"tools/call","params":{
                      "name":"manage_skill",
                      "arguments":{"action":"delete","skillCode":"SCRIBE_SUBTITLE_STYLE"}
                    }}
                    """);
            JsonNode delRes = mapper.readTree(delResp.getBody()).at("/result");
            assertFalse(delRes.path("isError").asBoolean());
            assertTrue(store.isEmpty());

            // 5. 拒绝删除非 SCRIBE_ 前缀后台技能
            ResponseEntity<String> badDelResp = transport.handle("""
                    {"jsonrpc":"2.0","id":5,"method":"tools/call","params":{
                      "name":"manage_skill",
                      "arguments":{"action":"delete","skillCode":"TECH_BLOG_WRITING"}
                    }}
                    """);
            assertTrue(mapper.readTree(badDelResp.getBody()).at("/result/isError").asBoolean());
        } finally {
            server.close();
        }
    }
}
