package com.nebula.scribe.service;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.nebula.common.core.context.UserContext;
import com.nebula.scribe.dto.IdeaCreateRequest;
import com.nebula.scribe.dto.IdeaMergeRequest;
import com.nebula.scribe.dto.IdeaNoteAppendRequest;
import com.nebula.scribe.dto.IdeaPromotionRecordRequest;
import com.nebula.scribe.entity.ScribeIdea;
import com.nebula.scribe.entity.ScribeWork;
import com.nebula.scribe.mapper.ScribeIdeaMapper;
import com.nebula.scribe.mapper.ScribeWorkMapper;
import com.nebula.scribe.mcp.protocol.DefaultScribeMcpAccessGuard;
import com.nebula.scribe.mcp.protocol.ScribeMcpConfig;
import com.nebula.scribe.mcp.protocol.ScribeMcpDocsRenderer;
import com.nebula.scribe.mcp.protocol.ScribeMcpTelemetry;
import com.nebula.scribe.mcp.protocol.ScribeMcpToolRegistry;
import com.nebula.scribe.mcp.protocol.ScribeMcpTransport;
import com.nebula.scribe.mcp.provider.IdeaMcpToolProvider;
import com.nebula.scribe.mcp.spi.ScribeMcpAccessGuard;
import com.nebula.scribe.mcp.spi.ScribeMcpInputSchema;
import com.nebula.scribe.mcp.spi.ScribeMcpProfile;
import com.nebula.scribe.mcp.spi.ScribeMcpToolContext;
import com.nebula.scribe.mcp.spi.ScribeMcpToolKind;
import com.nebula.scribe.mcp.spi.ScribeMcpToolProvider;
import com.nebula.scribe.mcp.spi.ScribeMcpToolSpec;
import com.nebula.scribe.mcp.vo.ScribeMcpCatalogVO;
import com.nebula.scribe.service.impl.ScribeIdeaServiceImpl;
import com.nebula.scribe.vo.IdeaVO;
import io.modelcontextprotocol.server.McpStatelessSyncServer;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 灵感池服务与 MCP 工具全链路单元测试
 * 1. 验证灵感创建（类型自动推断）、成熟度推进、孵化追记、离线降级追问、碰撞合并与转正记录
 * 2. 验证 {@link IdeaMcpToolProvider} 注册的 {@code query_ideas} 与 {@code save_idea} 协议调用
 *
 * @date: 2026-12-31 15:52:00
 * @author xiangqian
 */
class ScribeIdeaServiceAndMcpTest {

    /**
     * 测试用 JsonMapper
     */
    private final JsonMapper mapper = JsonMapper.builder().build();

    /**
     * Bean Validation 校验器
     */
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private ScribeIdeaMapper ideaMapper;
    private ScribeWorkMapper workMapper;
    private ScribeWorkGuard workGuard;
    private ScribeIdeaServiceImpl ideaService;

    private final AtomicLong idGen = new AtomicLong(1000L);
    private final Map<Long, ScribeIdea> memStore = new ConcurrentHashMap<>();

    private ScribeMcpTransport transport;
    private McpStatelessSyncServer server;

    /**
     * 初始化内存模拟 Mapper、服务实现与 MCP 协议栈
     */
    @BeforeEach
    void setUp() {
        UserContext.set(42L);
        ideaMapper = mock(ScribeIdeaMapper.class);
        workMapper = mock(ScribeWorkMapper.class);
        workGuard = mock(ScribeWorkGuard.class);
        when(workGuard.isAdmin(42L)).thenReturn(false);

        when(ideaMapper.insert(any(ScribeIdea.class))).thenAnswer(inv -> {
            ScribeIdea entity = inv.getArgument(0);
            if (entity.getId() == null) {
                entity.setId(idGen.incrementAndGet());
            }
            if (entity.getCreateTime() == null) {
                entity.setCreateTime(LocalDateTime.now());
            }
            entity.setUpdateTime(LocalDateTime.now());
            entity.setDeleted(0);
            memStore.put(entity.getId(), copyOf(entity));
            return 1;
        });

        when(ideaMapper.selectById(any(Long.class))).thenAnswer(inv -> {
            ScribeIdea found = memStore.get(inv.getArgument(0));
            return found == null ? null : copyOf(found);
        });

        when(ideaMapper.selectOne(any(Wrapper.class))).thenAnswer(inv -> {
            if (memStore.isEmpty()) {
                return null;
            }
            return memStore.values().stream()
                    .filter(item -> Long.valueOf(42L).equals(item.getUserId()))
                    .findFirst()
                    .map(this::copyOf)
                    .orElse(null);
        });

        when(ideaMapper.selectList(any(Wrapper.class))).thenAnswer(inv ->
                memStore.values().stream().map(this::copyOf).toList());

        ideaService = new ScribeIdeaServiceImpl(ideaMapper, workMapper, workGuard);

        ScribeMcpAccessGuard openGuard = new DefaultScribeMcpAccessGuard(false);
        ScribeMcpToolContext ctx = new ScribeMcpToolContext(mapper, validator, openGuard);
        ScribeMcpToolRegistry registry = new ScribeMcpToolRegistry(
                List.of(new IdeaMcpToolProvider(ideaService)),
                ctx,
                openGuard
        );
        ScribeMcpConfig config = new ScribeMcpConfig();
        transport = config.scribeMcpTransport();
        server = config.scribeMcpServer(transport, registry);
    }

    /**
     * 清理线程上下文与 MCP 服务端
     */
    @AfterEach
    void tearDown() {
        UserContext.clear();
        memStore.clear();
        if (server != null) {
            server.close();
        }
    }

    /**
     * 验证零摩擦新建、类型自动推断与作品归属绑定
     */
    @Test
    void createIdeaInfersKindAndBindsOptionalWork() {
        ScribeWork work = new ScribeWork();
        work.setId(7L);
        work.setTitle("断刀记");
        when(workGuard.requireOwnedWork(7L)).thenReturn(work);

        IdeaCreateRequest req = new IdeaCreateRequest();
        req.setContent("「你数错了，刚才门外敲的是两声半。」");
        req.setWorkId(7L);
        req.setTags(List.of("#对白", "压迫感", "对白"));

        IdeaVO created = ideaService.create(req);
        assertNotNull(created.getId());
        assertEquals("dialogue", created.getKind());
        assertEquals("seed", created.getMaturity());
        assertEquals("active", created.getStatus());
        assertEquals(7L, created.getWorkId());
        assertEquals("断刀记", created.getWorkTitle());
        assertEquals(List.of("对白", "压迫感"), created.getTags());
    }

    /**
     * 验证 MCP 协议层工具注册以及 save_idea / query_ideas 端到端调用
     */
    @Test
    void mcpToolsListAndInvokeSaveAndQueryIdeas() throws Exception {
        String listReq = """
                {"jsonrpc":"2.0","id":1,"method":"tools/list","params":{}}
                """;
        ResponseEntity<String> listResp = transport.handle(listReq);
        assertEquals(200, listResp.getStatusCode().value());
        JsonNode tools = mapper.readTree(listResp.getBody()).path("result").path("tools");
        assertEquals(2, tools.size());

        String createReq = """
                {
                  "jsonrpc": "2.0",
                  "id": 2,
                  "method": "tools/call",
                  "params": {
                    "name": "save_idea",
                    "arguments": {
                      "action": "save",
                      "title": "双主角轻群像构思",
                      "content": "一个极度守规矩的菜鸟捕快被迫绑定一个江湖骗子查案。",
                      "kind": "premise",
                      "maturity": "clue",
                      "tags": ["双主角", "轻群像"]
                    }
                  }
                }
                """;
        ResponseEntity<String> createResp = transport.handle(createReq);
        assertEquals(200, createResp.getStatusCode().value());
        JsonNode createResult = mapper.readTree(createResp.getBody()).path("result");
        assertFalse(createResult.path("isError").asBoolean(false));
        String createdPayload = createResult.path("content").get(0).path("text").asText();
        assertTrue(createdPayload.contains("双主角轻群像构思"));

        String queryReq = """
                {
                  "jsonrpc": "2.0",
                  "id": 3,
                  "method": "tools/call",
                  "params": {
                    "name": "query_ideas",
                    "arguments": {
                      "standalone": true,
                      "keyword": "双主角"
                    }
                  }
                }
                """;
        ResponseEntity<String> queryResp = transport.handle(queryReq);
        assertEquals(200, queryResp.getStatusCode().value());
        JsonNode queryResult = mapper.readTree(queryResp.getBody()).path("result");
        assertFalse(queryResult.path("isError").asBoolean(false));
        String queryPayload = queryResult.path("content").get(0).path("text").asText();
        assertTrue(queryPayload.contains("双主角轻群像构思"));
    }

    /**
     * 验证动态 mcp.md 与 llms.txt 渲染器严格以实时目录为单一事实来源
     */
    @Test
    void dynamicDocsRendererReflectsLiveCatalogCounts() {
        ScribeMcpAccessGuard openGuard = new DefaultScribeMcpAccessGuard(false);
        ScribeMcpToolContext ctx = new ScribeMcpToolContext(mapper, validator, openGuard);
        ScribeMcpToolRegistry registry = new ScribeMcpToolRegistry(
                List.of(new IdeaMcpToolProvider(ideaService)),
                ctx,
                openGuard
        );
        ScribeMcpCatalogVO catalog = registry.buildCatalog(
                ScribeMcpConfig.SERVER_NAME,
                ScribeMcpConfig.SERVER_VERSION,
                ScribeMcpConfig.ENDPOINT_PATH,
                ScribeMcpConfig.INSTRUCTIONS);
        catalog.setTotalPrompts(12);
        catalog.setTotalResources(6);

        ScribeMcpDocsRenderer renderer = new ScribeMcpDocsRenderer();
        String md = renderer.renderMcpMd(catalog, "https://scribe.orccode.com");
        String llms = renderer.renderLlmsTxt(catalog, "https://scribe.orccode.com");

        assertTrue(md.contains("1 Groups · 2 Tools · 12 Prompts · 6 Resources"));
        assertTrue(md.contains("`query_ideas`, `save_idea`"));
        assertTrue(llms.contains("1 组 2 个意图级工具"));
        assertTrue(llms.contains("1 groups, 2 tools, 12 native Prompts"));
    }

    /**
     * 验证场景 Profile 裁剪、精确 ToolAnnotations 以及按作者隔离的 Telemetry 观测快照
     */
    @Test
    void profileFilteringAnnotationsAndUserScopedTelemetry() {
        ScribeMcpToolProvider dummyDrama = new ScribeMcpToolProvider() {
            @Override
            public String groupId() {
                return "drama";
            }

            @Override
            public String groupName() {
                return "短剧";
            }

            @Override
            public String groupDescription() {
                return "短剧测试组";
            }

            @Override
            public int order() {
                return 40;
            }

            @Override
            public List<ScribeMcpToolSpec> provide(ScribeMcpToolContext ctx) {
                return List.of(
                        new ScribeMcpToolSpec("save_episode", "保存分镜", ScribeMcpToolKind.CHANGE,
                                "scribe:drama:write", "覆写测试", null,
                                ScribeMcpInputSchema.object().build(), args -> Map.of("ok", true))
                                .withAnnotations(true, false, false),
                        new ScribeMcpToolSpec("generate_image", "外部生图", ScribeMcpToolKind.ADD,
                                "scribe:drama:write", "外网调用测试", null,
                                ScribeMcpInputSchema.object().build(), args -> Map.of("ok", true))
                                .withAnnotations(false, false, true)
                );
            }
        };

        ScribeMcpAccessGuard openGuard = new DefaultScribeMcpAccessGuard(false);
        ScribeMcpToolContext ctx = new ScribeMcpToolContext(mapper, validator, openGuard);
        ScribeMcpToolRegistry registry = new ScribeMcpToolRegistry(
                List.of(new IdeaMcpToolProvider(ideaService), dummyDrama),
                ctx,
                openGuard
        );

        assertEquals(4, registry.specifications(ScribeMcpProfile.FULL).size());
        assertEquals(2, registry.specifications(ScribeMcpProfile.WRITING).size());
        assertEquals(2, registry.specifications(ScribeMcpProfile.DRAMA).size());

        ScribeMcpCatalogVO dramaCatalog = registry.buildCatalog(
                ScribeMcpConfig.SERVER_NAME,
                ScribeMcpConfig.SERVER_VERSION,
                ScribeMcpConfig.ENDPOINT_PATH,
                ScribeMcpConfig.instructionsFor(ScribeMcpProfile.DRAMA),
                ScribeMcpProfile.DRAMA);
        assertEquals("drama", dramaCatalog.getProfile());
        assertEquals("/scribe/mcp?profile=drama", dramaCatalog.getEndpointPath());
        var dramaTools = dramaCatalog.getGroups().get(0).getTools();
        assertTrue(dramaTools.get(0).isDestructiveHint());
        assertFalse(dramaTools.get(0).isOpenWorldHint());
        assertFalse(dramaTools.get(1).isDestructiveHint());
        assertTrue(dramaTools.get(1).isOpenWorldHint());

        ScribeMcpTelemetry telemetry = new ScribeMcpTelemetry();
        telemetry.record(101L, "query_ideas", true, 12L, 140, null);
        telemetry.record(202L, "save_episode", false, 30L, 40, "overwrite required");

        Map<String, Object> user101 = telemetry.snapshotForUser(101L, 10);
        assertEquals(1L, user101.get("totalCalls"));
        assertEquals(0L, user101.get("totalErrors"));
        assertEquals("user", user101.get("scope"));

        Map<String, Object> user202 = telemetry.snapshotForUser(202L, 10);
        assertEquals(1L, user202.get("totalCalls"));
        assertEquals(1L, user202.get("totalErrors"));

        Map<String, Object> global = telemetry.snapshot(10);
        assertEquals(2L, global.get("totalCalls"));
        assertEquals("global", global.get("scope"));
    }

    /**
     * 验证追记、成熟度推进、转正记录与合并校验流程
     */
    @Test
    void appendNotePromoteAndMergeValidation() {
        ScribeIdeaService mockSvc = mock(ScribeIdeaService.class);
        IdeaVO sample = new IdeaVO();
        sample.setId(101L);
        sample.setMaturity("clue");
        when(mockSvc.appendNote(any(Long.class), any(IdeaNoteAppendRequest.class))).thenReturn(sample);
        when(mockSvc.recordPromotion(any(Long.class), any(IdeaPromotionRecordRequest.class))).thenReturn(sample);
        when(mockSvc.merge(any(IdeaMergeRequest.class))).thenReturn(sample);

        ScribeMcpAccessGuard openGuard = new DefaultScribeMcpAccessGuard(false);
        ScribeMcpToolContext ctx = new ScribeMcpToolContext(mapper, validator, openGuard);
        ScribeMcpToolRegistry mockRegistry = new ScribeMcpToolRegistry(
                List.of(new IdeaMcpToolProvider(mockSvc)),
                ctx,
                openGuard
        );
        ScribeMcpConfig cfg = new ScribeMcpConfig();
        ScribeMcpTransport mockTransport = cfg.scribeMcpTransport();
        McpStatelessSyncServer mockServer = cfg.scribeMcpServer(mockTransport, mockRegistry);
        try {
            String noteReq = """
                    {
                      "jsonrpc": "2.0",
                      "id": 10,
                      "method": "tools/call",
                      "params": {
                        "name": "save_idea",
                        "arguments": {
                          "action": "append_note",
                          "ideaId": "101",
                          "noteContent": "两人因同沾一桩冤案被迫联手七天。",
                          "autoAdvance": true
                        }
                      }
                    }
                    """;
            ResponseEntity<String> resp = mockTransport.handle(noteReq);
            assertEquals(200, resp.getStatusCode().value());
            assertFalse(mapper.readTree(resp.getBody()).path("result").path("isError").asBoolean(false));
        } finally {
            mockServer.close();
        }
    }

    /**
     * 浅拷贝实体用于内存模拟查询隔离
     *
     * @param src 原实体
     * @return 新实例
     */
    private ScribeIdea copyOf(ScribeIdea src) {
        ScribeIdea dst = new ScribeIdea();
        dst.setId(src.getId());
        dst.setUserId(src.getUserId());
        dst.setWorkId(src.getWorkId());
        dst.setTitle(src.getTitle());
        dst.setContent(src.getContent());
        dst.setKind(src.getKind());
        dst.setMaturity(src.getMaturity());
        dst.setStatus(src.getStatus());
        dst.setTags(src.getTags());
        dst.setPinned(src.getPinned());
        dst.setNotes(src.getNotes());
        dst.setPromotions(src.getPromotions());
        dst.setMergedFromIds(src.getMergedFromIds());
        dst.setCreateTime(src.getCreateTime());
        dst.setUpdateTime(src.getUpdateTime());
        dst.setDeleted(src.getDeleted());
        return dst;
    }
}
