package com.nebula.scribe.video;

/**
 * 异步视频生成任务提交回执记录
 * 1. 返回上游任务标识、初始状态及可选重编译工作流 JSON（当素材上传后替换了 ComfyUI 内部文件名时）
 *
 * @param externalTaskId       上游外部任务 ID（如 ComfyUI prompt_id；离线导出模式可为空）
 * @param initialStatus        初始状态：PENDING / SUBMITTED / RUNNING
 * @param initialProgress      初始进度百分比（0~100）
 * @param resolvedWorkflowJson 替换真实文件名后的最终 Workflow JSON（可为空，为空则沿用原值）
 * @param message              提示说明
 * @date: 2026-12-31 19:55:00
 * @author xiangqian
 */
public record VideoSubmitResult(
        /**
         * 上游外部任务 ID
         */
        String externalTaskId,
        /**
         * 初始任务状态
         */
        String initialStatus,
        /**
         * 初始进度百分比
         */
        int initialProgress,
        /**
         * 最终注入 ComfyUI 文件名后的 Workflow JSON
         */
        String resolvedWorkflowJson,
        /**
         * 提示说明
         */
        String message
) {
}
