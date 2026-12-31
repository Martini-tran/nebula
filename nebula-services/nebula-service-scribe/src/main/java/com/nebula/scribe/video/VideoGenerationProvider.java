package com.nebula.scribe.video;

import java.util.Set;

/**
 * 统一视频生成提供商 SPI 契约
 * 1. 屏蔽本机/云端 ComfyUI API、商业视频模型及离线 Workflow 导出之间的协议差异
 * 2. 新增商业提供商（如可灵 / 即梦 / Veo / Runway）只需实现该接口并注册为 Spring Bean 即可自动接入任务队列
 *
 * @date: 2026-12-31 19:55:00
 * @author xiangqian
 */
public interface VideoGenerationProvider {

    /**
     * 提供商唯一编码（如 comfyui_local / comfyui_cloud / workflow_export）
     *
     * @return 提供商编码
     */
    String providerCode();

    /**
     * 提供商中文展示名称
     *
     * @return 展示名称
     */
    String displayName();

    /**
     * 声明当前提供商支持的高控视频能力集合
     *
     * @return 能力集合
     */
    Set<VideoCapability> capabilities();

    /**
     * 判断提供商是否已完成基础配置（或支持通过每次请求传入的覆写地址运行）
     *
     * @param overrideBaseUrl 可选覆写服务地址
     * @return true 表示可直接发起任务
     */
    boolean isAvailable(String overrideBaseUrl);

    /**
     * 异步提交视频生成或 Depth 重绘任务
     *
     * @param command 标准化视频生成命令
     * @return 提交回执（包含外部任务 ID 与初始状态）
     */
    VideoSubmitResult submit(VideoGenerationCommand command);

    /**
     * 主动查询外部任务执行进度与临时产物直链
     *
     * @param externalTaskId  外部任务 ID
     * @param overrideBaseUrl 可选覆写服务地址
     * @param overrideApiKey  可选覆写密钥
     * @return 轮询结果
     */
    VideoPollResult poll(String externalTaskId, String overrideBaseUrl, String overrideApiKey);
}
