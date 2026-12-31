package com.nebula.common.media.image;

/**
 * 用户级自定义 AI 生图运行时配置
 * 1. 承载按用户动态解析的生图接口地址、明文 API Key 与默认尺寸参数
 * 2. 仅在内存中短期传递，严禁序列化返回前端或打印至日志
 *
 * @param provider    服务商标识
 * @param baseUrl     生图 API 根地址
 * @param apiKey      明文 API Key
 * @param model       模型名称（可为空）
 * @param defaultSize 默认像素尺寸
 * @param timeoutMs   请求超时毫秒数
 * @date: 2026-12-31 09:56:00
 * @author xiangqian
 */
public record CustomImageConfig(
        /**
         * 服务商标识
         */
        String provider,
        /**
         * 生图 API 根地址
         */
        String baseUrl,
        /**
         * 明文 API Key
         */
        String apiKey,
        /**
         * 模型名称（可为空）
         */
        String model,
        /**
         * 默认像素尺寸
         */
        String defaultSize,
        /**
         * 请求超时毫秒数
         */
        Integer timeoutMs
) {
}
