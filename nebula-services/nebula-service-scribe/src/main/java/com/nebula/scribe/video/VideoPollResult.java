package com.nebula.scribe.video;

/**
 * 外部视频生成任务轮询结果记录
 * 1. 描述当前上游任务状态、进度百分比、完成后产物的临时下载直链与媒体类型
 *
 * @param status          当前状态：SUBMITTED / RUNNING / SUCCEEDED / FAILED
 * @param progress        进度百分比（0~100）
 * @param outputUrl       上游生成的临时产物下载直链（仅 SUCCEEDED 时非空）
 * @param outputMediaKind 产物媒体类型：video / image
 * @param errorMessage    失败原因（仅 FAILED 时非空）
 * @date: 2026-12-31 19:55:00
 * @author xiangqian
 */
public record VideoPollResult(
        /**
         * 当前状态
         */
        String status,
        /**
         * 进度百分比
         */
        int progress,
        /**
         * 上游临时产物直链
         */
        String outputUrl,
        /**
         * 产物媒体类型：video / image
         */
        String outputMediaKind,
        /**
         * 失败错误信息
         */
        String errorMessage
) {
}
