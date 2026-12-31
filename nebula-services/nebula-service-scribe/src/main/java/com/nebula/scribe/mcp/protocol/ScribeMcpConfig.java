package com.nebula.scribe.mcp.protocol;

import com.nebula.scribe.mcp.spi.ScribeMcpAccessGuard;
import com.nebula.scribe.mcp.spi.ScribeMcpProfile;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpStatelessSyncServer;
import io.modelcontextprotocol.spec.McpSchema;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/**
 * 写作台 MCP 服务端 Spring 装配配置
 * 1. 装配独立的 {@code scribeMcpTransport} 与 {@code scribeMcpServer} Bean，避免聚合部署下与其它服务撞名
 * 2. 提供精简的分场景握手指令（{@code full / writing / drama}），显著压缩每轮 Context Token 开销
 *
 * @date: 2026-12-26 17:48:00
 * @author xiangqian
 */
@Configuration
public class ScribeMcpConfig {

    /**
     * MCP 服务端标识名
     */
    public static final String SERVER_NAME = "nebula-scribe";

    /**
     * MCP 服务端版本号
     */
    public static final String SERVER_VERSION = "1.0.0";

    /**
     * MCP 相对端点路径
     */
    public static final String ENDPOINT_PATH = "/scribe/mcp";

    /**
     * 全量模式精简握手说明（详细短剧编导/I2V 细则按需通过 scribe://skills/* 与 prompts/get 读取）
     */
    public static final String INSTRUCTIONS = """
            Nebula Scribe 小说创作与短剧制片 MCP（按当前凭证作者隔离，支持 ?profile=writing|drama 裁剪工具集）。
            1. 灵感与写作：先查 query_ideas / get_work_bible(sections=["toc"]) / get_writing_context；改章前先调 get_chapter 取 paragraphs(1-indexed) 与 revision，带 revision 调 save_chapter 防覆盖；整部剧情导入用 upload_plot_package；写完章节用 save_work_memory 更新 L0~L2 记忆。
            2. 短剧分镜与动静分离：拆镜或生图前调 get_drama_context(workId, episodeId)；严格分离 imagePrompt（首帧静图词）与 videoPrompt（I2V 单动作/运镜/护栏，不重抄外貌画风）；单镜改词调 save_episode(shotId=...)；整集覆盖需显式 overwrite=true；多模态审图传 includePreview=true 后调 save_shot_media(action="select_take") 或 save_casting(action="set_primary_image")。
            3. 生图与大视频上传：定妆用 generate_casting_image，首帧用 generate_storyboard_keyframe，封面用 generate_image；>15MB 本地视频用同 apikey 走 POST /api/scribe/media/works/{workId}/episodes/{episodeId}/shots/{shotId}/takes/upload。
            4. 规范按需加载：详细制片 SOP 与过审模板请读只读资源 scribe://skills、scribe://prompts 或调用 get_prompt_templates / get_skills。所有 ID 按数字字符串收发。
            """;

    /**
     * 小说写作模式精简握手说明（不含短剧与生图冗余规则，极大节省 Token）
     */
    public static final String WRITING_INSTRUCTIONS = """
            Nebula Scribe 小说构思与长篇写作 MCP（writing 轻量模式，按当前作者隔离）。
            1. 开书前构思：用 query_ideas / save_idea 记录、追问孵化、合并灵感并记录转正去向（workId 可留空作独立脑洞）。
            2. 写作防覆盖：续写前调 get_work_bible(sections=["toc"]) 与 get_writing_context；改章前调 get_chapter 获取最新 revision 与 1-indexed 段落，再带 revision 调 save_chapter。
            3. 世界观与记忆：设定/关系/时间线用 query_world_data & save_world_data；整部剧情包一次导入用 upload_plot_package；写完章节用 save_work_memory 回写 L0~L2 记忆，search_work_memory 检索历史伏笔与段落。
            """;

    /**
     * 短剧制片模式精简握手说明
     */
    public static final String DRAMA_INSTRUCTIONS = """
            Nebula Scribe 短剧定妆、分镜与发行 MCP（drama 制片模式，按当前作者隔离）。
            1. 拆镜与双提示词：先调 get_drama_context(workId, episodeId) 读取带 1-indexed 段落的原文、绑定设定、定妆图组与可用过审策略；imagePrompt（静态首帧）与 videoPrompt（I2V 单动作/控速运镜）严格分离；首次生成 videoPrompt 前若用户未指定过审策略请先询问确认。
            2. 出图与多模态审图：定妆用 generate_casting_image（先正脸 Anchor 再多视角 i2i），分镜首帧用 generate_storyboard_keyframe（串行调用），封面用 generate_image；审图传 includePreview=true 后用 save_shot_media(action="select_take") 选主图。
            3. 完整 G1~G4 制片 SOP 请按需读取 scribe://skills 或 get_skills / get_prompt_templates。>15MB 本地视频走流式 multipart 接口上传。
            """;

    /**
     * 按场景 Profile 获取对应的精简握手说明
     *
     * @param profile 场景工具集配置
     * @return 握手 instructions 文本
     */
    public static String instructionsFor(ScribeMcpProfile profile) {
        if (profile == null) {
            return INSTRUCTIONS;
        }
        return switch (profile) {
            case WRITING -> WRITING_INSTRUCTIONS;
            case DRAMA -> DRAMA_INSTRUCTIONS;
            case FULL -> INSTRUCTIONS;
        };
    }

    /**
     * 注册默认写作台 MCP 访问守卫（可通过自定义 {@link ScribeMcpAccessGuard} Bean 覆盖）
     *
     * @param enforceScope 是否启用细粒度 Scope 校验（默认 false，暂不区分权限）
     * @return 默认访问守卫实现
     */
    @Bean
    @ConditionalOnMissingBean(ScribeMcpAccessGuard.class)
    public ScribeMcpAccessGuard scribeMcpAccessGuard(
            @Value("${nebula.scribe.mcp.enforce-scope:false}") boolean enforceScope) {
        return new DefaultScribeMcpAccessGuard(enforceScope);
    }

    /**
     * 注册写作台专用全量 MCP 无状态传输适配器（协议层使用 Jackson 默认配置，不干扰 REST JsonMapper）
     *
     * @return 传输适配器实例
     */
    @Bean
    public ScribeMcpTransport scribeMcpTransport() {
        return new ScribeMcpTransport(new JacksonMcpJsonMapper(JsonMapper.shared()));
    }

    /**
     * 注册写作台全量无状态同步 MCP 服务端，自动挂载全部 Tools、原生 Prompts 与只读 Resources
     *
     * @param transport              传输适配器
     * @param registry               工具注册中心
     * @param promptResourceRegistry 原生 Prompts 与只读 Resources 注册中心
     * @return 无状态同步 MCP 服务端
     */
    @Bean(destroyMethod = "close")
    public McpStatelessSyncServer scribeMcpServer(ScribeMcpTransport transport,
                                                  ScribeMcpToolRegistry registry,
                                                  ScribeMcpPromptResourceRegistry promptResourceRegistry) {
        return buildServerForProfile(transport, registry, promptResourceRegistry, ScribeMcpProfile.FULL);
    }

    /**
     * 兼容构造重载（仅挂载工具注册中心，供既有单元测试直接构建轻量 MCP 服务端）
     *
     * @param transport 传输适配器
     * @param registry  工具注册中心
     * @return 无状态同步 MCP 服务端
     */
    public McpStatelessSyncServer scribeMcpServer(ScribeMcpTransport transport, ScribeMcpToolRegistry registry) {
        return buildServerForProfile(transport, registry, null, ScribeMcpProfile.FULL);
    }

    /**
     * 按指定场景 Profile 构建无状态 MCP 服务端实例
     *
     * @param transport              传输适配器
     * @param registry               工具注册中心
     * @param promptResourceRegistry 原生 Prompts 与 Resources 注册中心（可为空）
     * @param profile                场景工具集配置
     * @return 无状态同步 MCP 服务端
     */
    public static McpStatelessSyncServer buildServerForProfile(ScribeMcpTransport transport,
                                                               ScribeMcpToolRegistry registry,
                                                               ScribeMcpPromptResourceRegistry promptResourceRegistry,
                                                               ScribeMcpProfile profile) {
        ScribeMcpProfile target = profile != null ? profile : ScribeMcpProfile.FULL;
        McpServer.StatelessSyncSpecification spec = McpServer.sync(transport)
                .serverInfo(SERVER_NAME, SERVER_VERSION)
                .instructions(instructionsFor(target))
                .immediateExecution(true)
                .tools(registry.specifications(target));

        if (promptResourceRegistry != null) {
            spec.capabilities(McpSchema.ServerCapabilities.builder()
                    .tools(false)
                    .prompts(false)
                    .resources(false, false)
                    .build());
            spec.prompts(promptResourceRegistry.promptSpecifications());
            spec.resources(promptResourceRegistry.resourceSpecifications());
            spec.resourceTemplates(promptResourceRegistry.resourceTemplateSpecifications());
        } else {
            spec.capabilities(McpSchema.ServerCapabilities.builder().tools(false).build());
        }
        return spec.build();
    }
}
