package com.nebula.scribe.video;

import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.Set;

/**
 * 离线 / 云端手工 ComfyUI Workflow 导出提供商实现
 * 1. 无需预先部署在线 ComfyUI 服务器即可生成完整参数化的可执行 Workflow JSON
 * 2. 创作者在本地 ComfyUI 或 RunningHub 跑完后，通过任务卡片上传成片即可完成 MinIO 归档与分镜回写
 *
 * @date: 2026-12-31 19:58:00
 * @author xiangqian
 */
@Component
public class WorkflowExportVideoProvider implements VideoGenerationProvider {

    /**
     * 提供商编码
     */
    public static final String CODE = "workflow_export";

    /**
     * 返回提供商编码
     *
     * @return {@code workflow_export}
     */
    @Override
    public String providerCode() {
        return CODE;
    }

    /**
     * 返回中文展示名称
     *
     * @return 展示名称
     */
    @Override
    public String displayName() {
        return "导出 ComfyUI Workflow（本机/RunningHub 手动跑片）";
    }

    /**
     * 支持全部高控模板的导出编译
     *
     * @return 能力集合
     */
    @Override
    public Set<VideoCapability> capabilities() {
        return EnumSet.allOf(VideoCapability.class);
    }

    /**
     * 离线导出模式始终可用
     *
     * @param overrideBaseUrl 忽略
     * @return 恒为 true
     */
    @Override
    public boolean isAvailable(String overrideBaseUrl) {
        return true;
    }

    /**
     * 生成处于 {@code PENDING} 状态的任务回执，等待用户下载 Workflow 跑片后回传成片
     *
     * @param command 标准化视频生成命令
     * @return 提交结果
     */
    @Override
    public VideoSubmitResult submit(VideoGenerationCommand command) {
        return new VideoSubmitResult(
                "export-" + command.jobId(),
                "PENDING",
                10,
                null,
                "已编译参数化 ComfyUI Workflow JSON，下载导入 ComfyUI 执行后直接回传成片即可自动入库分镜"
        );
    }

    /**
     * 离线导出模式不支持远端轮询，返回当前等待回传提示
     *
     * @param externalTaskId  导出标识
     * @param overrideBaseUrl 忽略
     * @param overrideApiKey  忽略
     * @return 等待上传状态
     */
    @Override
    public VideoPollResult poll(String externalTaskId, String overrideBaseUrl, String overrideApiKey) {
        return new VideoPollResult("PENDING", 10, null, "video", null);
    }
}
