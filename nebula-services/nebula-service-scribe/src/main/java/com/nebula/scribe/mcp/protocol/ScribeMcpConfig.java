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
            Nebula Scribe 小说创作与短剧制片工作台 MCP 服务（读写的均为当前凭证所属作者名下作品）。

            【核心使用规范】
            1. 续写/润色既有作品前：先调 get_work_bible 一次获取作品元信息、目录、画风圣经、固定设定与角色音色；改章前先调 get_chapter 读取最新正文和 revision，再带 revision 调 save_chapter（防并发覆盖）。
            2. 本地 AI 生成整部剧情/章节后上传到平台查看：
               - 整部新剧情（含作品、分卷、章节、人物/地点设定、人物关系网、时间线、画风与音色）优先用 upload_plot_package 一次性事务上传，支持全部用中文名/章节标题互相引用，无需提前记数据库 ID；
               - 批量推送多章正文用 batch_upload_chapters，重推修订版可带 updateByTitle=true。
            3. 短剧分镜与生视频回写：
               - 拆镜或出图前先调 get_episode_pack 获取该集分镜、关联原文段落、时间线、定妆参考图组与画风圣经；
               - 短剧遵循「前 3 秒黄金钩子、避免连续 3 镜低张力、集尾强卡点、按角色语速控台词字数」；
               - save_episode_shots 在该集已有镜头时默认拒绝静默覆盖，需合并后显式传 overwrite=true；
               - 外部生图/生视频完成后，单镜回写首帧或视频请优先用 upload_storyboard_media（支持 Base64 上传≤15MB 与外部临时链接永久转存 MinIO）或 append_shot_take，避免重写整集；
               - 大于 15MB 的本地高清 MP4/WebM/MOV 视频，直接凭相同 apikey 请求头走流式表单上传 POST /api/scribe/media/works/{workId}/episodes/{episodeId}/shots/{shotId}/takes/upload（单文件最大 100MB，一步完成上传 MinIO 并写入镜头 Take）。
            4. 公共提示词库与站内 AI 生图（面向 Codex / 本地 AI 编导）：
               - 本服务已接入站内 AI 生图能力（Rova OpenAI 兼容文生图 + 参考图图生图）及平台共享 ai_prompt 数据库提示词库；
               - 生图前先调 get_image_generation_capability 与 list_prompt_templates / get_prompt_template 查看模板规范与画幅参数，再结合作品画风圣经与设定撰写精细提示词；
               - 人物/场景/道具出图直接调 generate_casting_image（先生成正面锚点图，后续多视角传 referenceImageIds 走图生图保持同一张脸），分镜首帧直接调 generate_storyboard_keyframe（默认自动附带绑定定妆主图并写入 Takes 池），单集 9:16 竖版封面可用 generate_image(saveAsEpisodeCover=true)；
               - 如需沉淀或迭代项目专属提示词模板，可调 save_prompt_template（限定 scribe.* 编码前缀）直接同步到共享 ai_prompt 表。
            5. 安全边界：所有 ID 统一按数字字符串收发；本服务不提供任何删除类工具，删除操作请在网页端完成。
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
     * 注册写作台无状态同步 MCP 服务端，自动挂载注册中心汇总的全部工具
     *
     * @param transport 传输适配器
     * @param registry  工具注册中心
     * @return 无状态同步 MCP 服务端
     */
    @Bean(destroyMethod = "close")
    public McpStatelessSyncServer scribeMcpServer(ScribeMcpTransport transport, ScribeMcpToolRegistry registry) {
        return McpServer.sync(transport)
                .serverInfo(SERVER_NAME, SERVER_VERSION)
                .instructions(INSTRUCTIONS)
                .capabilities(McpSchema.ServerCapabilities.builder().tools(false).build())
                .immediateExecution(true)
                .tools(registry.specifications())
                .build();
    }
}
