package com.nebula.scribe.mcp.protocol;

import com.nebula.scribe.mcp.spi.ScribeMcpAccessGuard;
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
 * 2. 开启 {@code immediateExecution(true)} 确保工具在请求线程同步运行并正确读取 {@code UserContext}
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
     * 初始化阶段下发给大模型客户端的协作与编导说明
     */
    public static final String INSTRUCTIONS = """
            Nebula Scribe 小说创作与短剧制片工作台 MCP 服务（26 个意图级工具，读写的均为当前凭证所属作者名下作品）。

            【核心使用规范】
            0. 灵感池与开书前头脑风暴：随时通过 query_ideas 查看作者的全局独立脑洞或作品内灵感，通过 save_idea（支持 save / append_note / advance / nudge / merge / record_promotion）零摩擦捕获闪念、追问孵化并记录转正去向。
            1. 续写/润色既有作品前：先调 get_work_bible（可传 sections 按需裁剪，如 sections=["toc"] 仅查目录）或读取只读资源 scribe://works/{workId}/bible；改章或拆镜前先调 get_chapter 读取最新正文、精确 1-indexed 段落列表（paragraphs，直接引用 index 作为分镜 sourceParagraphs）与 revision，再带 revision 调 save_chapter（防并发覆盖）。
            2. 本地 AI 生成整部剧情/章节后上传到平台查看：
               - 整部新剧情（含作品、分卷、章节、设定、关系网、时间线、画风与音色）优先用 upload_plot_package 一次性事务上传，支持全部用中文名/章节标题互相引用；
               - 新建/更新作品与分卷用 save_work；新建单章、带乐观锁保存单章或批量推送多章正文统一用 save_chapter（批量传 chapters 数组，重推修订版可带 updateByTitle=true）；
               - 写完一章后用 save_work_memory 一次性回写 L0 文风、L1 章节记忆卡、L2 伏笔账本与实体状态快照。
            3. 短剧分镜、双提示词动静分离、多模态亲眼审图与生视频回写：
               - 拆镜或出图前先调 get_drama_context(workId, episodeId) 获取该集分镜、带精确 1-indexed 段落号的原文（sourceChapters[].paragraphs）、绑定角色/场景/道具的完整设定（referencedLore）、定妆参考图组（castingGroups）、全剧画风圣经及逐镜缺口体检（promptDiagnostics）；不传 episodeId 则返回全剧列表与发行概览；
               - 图片提示词与视频提示词严格分离（铁律）：每个镜头必须区分 imagePrompt（首帧生图词，含定妆外貌/服装/场景材质/画风圣经，供 generate_storyboard_keyframe 生首帧）与 videoPrompt（图生视频词，严格动静分离，禁止重抄静态外貌与画风，只写单动作/微物理/单一控速运镜/防变形护栏）；若 referencedLore 中角色为欧美/非东亚面孔，请使用英文撰写 videoPrompt 并设置 videoConfig.promptLang='en' 与 stabilityAnchor 以防“欧变亚”；单镜局部改词直接调 save_episode(workId, episodeId, shotId, imagePrompt/videoPrompt/videoConfig)，无需重写整集；
               - 视频提示词过审策略确认门（重要）：在首次为某集设计或批量改写 videoPrompt 前，若用户尚未明确指定平台审核策略或“不使用策略”，请先展示 get_drama_context 返回的 availableVideoPolicies（或调用 get_prompt_templates(prefix="scribe.video.policy.")）请用户选择要套用的平台过审策略（支持多选，或选择「不使用合规模板」），待用户确认后再结合所选策略与 scribe.video.i2v.* 运镜模板生成最终 videoPrompt；
               - 多模态审图选主图闭环：调用 get_drama_context(workId, episodeId, shotId, includePreview=true, allTakes=true) 或 list_casting_groups(workId, groupId, includePreview=true) 可直接以 MCP ImageContent 返回低体积 JPEG 缩略图，供多模态 AI 亲眼对比构图、人物一致性与手指细节，随后直接调 save_shot_media(action="select_take") 或 save_casting(action="set_primary_image") 切换主图；
               - 短剧遵循「前 3 秒黄金钩子、避免连续 3 镜低张力、集尾强卡点、按角色语速控台词字数」；
               - save_episode 保存整集 shots 时默认拒绝静默覆盖已有镜头，需合并后显式传 overwrite=true；
               - 外部生图/生视频完成后，单镜回写首帧或视频请用 save_shot_media（支持 Base64 上传≤15MB 与外部临时链接永久转存 MinIO），避免重写整集；
               - 大于 15MB 的本地高清 MP4/WebM/MOV 视频，直接凭相同 apikey 请求头走流式表单上传 POST /api/scribe/media/works/{workId}/episodes/{episodeId}/shots/{shotId}/takes/upload（单文件最大 100MB，一步完成上传 MinIO 并写入镜头 Take）。
            4. MCP 原生 Prompts、只读 Resources 与站内 AI 生图：
               - 本服务已将共享表 ai_prompt（scribe.* 模板）同步注册为 MCP 原生 Prompts（prompts/list & prompts/get），并开放只读资源 scribe://capabilities、scribe://prompts、scribe://prompts/{promptCode} 与 scribe://works/{workId}/bible；
               - 站内 AI 生图职责分离：定妆参考图调 generate_casting_image，分镜首帧调 generate_storyboard_keyframe，通用配图或单集 9:16 封面调 generate_image(saveAsEpisodeCover=true)；
               - 查询/渲染提示词与探测生图能力用 get_prompt_templates，保存/记录反馈/AI 优化模板用 manage_prompt_template（限定 scribe.* 编码前缀）。
            5. 制片技能管理（共享 ai_skill）：
               - 已开放 get_skills 与 manage_skill 工具及只读资源 scribe://skills、scribe://skills/{skillCode}，支持对 SCRIBE_* 制片技能进行增删改查并实时同步至前台「制片技能」页面与后台 Manager。
            6. 安全边界：所有 ID 统一按数字字符串收发；除限定 SCRIBE_* 前缀的 manage_skill(action="delete") 外，作品/章节/分镜等核心创作数据不提供删除类工具，删除操作请在网页端完成。
            """;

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
     * 注册写作台专用 MCP 无状态传输适配器（协议层使用 Jackson 默认配置，不干扰 REST JsonMapper）
     *
     * @return 传输适配器实例
     */
    @Bean
    public ScribeMcpTransport scribeMcpTransport() {
        return new ScribeMcpTransport(new JacksonMcpJsonMapper(JsonMapper.shared()));
    }

    /**
     * 注册写作台无状态同步 MCP 服务端，自动挂载全部 Tools、原生 Prompts 与只读 Resources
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
        McpServer.StatelessSyncSpecification spec = McpServer.sync(transport)
                .serverInfo(SERVER_NAME, SERVER_VERSION)
                .instructions(INSTRUCTIONS)
                .immediateExecution(true)
                .tools(registry.specifications());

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

    /**
     * 兼容构造重载（仅挂载工具注册中心，供既有单元测试直接构建轻量 MCP 服务端）
     *
     * @param transport 传输适配器
     * @param registry  工具注册中心
     * @return 无状态同步 MCP 服务端
     */
    public McpStatelessSyncServer scribeMcpServer(ScribeMcpTransport transport, ScribeMcpToolRegistry registry) {
        return scribeMcpServer(transport, registry, null);
    }
}
