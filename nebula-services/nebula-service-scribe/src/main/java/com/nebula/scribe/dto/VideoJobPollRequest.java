package com.nebula.scribe.dto;

import lombok.Data;

/**
 * 主动轮询异步视频任务请求对象
 * 1. 允许通过 POST 请求体安全透传临时覆写的 ComfyUI 服务地址与鉴权密钥，避免密钥出现在 URL 查询参数中
 *
 * @date: 2026-12-31 20:10:00
 * @author xiangqian
 */
@Data
public class VideoJobPollRequest {

    /**
     * 可选覆写外部提供商 API 根地址（如本机或云端 ComfyUI 地址）
     */
    private String providerBaseUrl;

    /**
     * 可选覆写外部提供商鉴权密钥（仅内存透传，不落库、不记录日志）
     */
    private String providerApiKey;
}
