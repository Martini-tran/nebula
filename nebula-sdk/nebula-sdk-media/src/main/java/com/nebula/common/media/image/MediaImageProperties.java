package com.nebula.common.media.image;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 公共 AI 生图服务配置属性
 * 1. 对接 OpenAI 兼容图片生成与参考图编辑接口（{@code /images/generations}、{@code /images/edits}）
 * 2. 默认关闭，生产与本地环境通过环境变量或本地配置注入密钥，严禁硬编码
 *
 * @date: 2026-12-31 09:56:00
 * @author xiangqian
 */
@Data
@ConfigurationProperties(prefix = "nebula.media.image")
public class MediaImageProperties {

    /**
     * 是否启用 AI 生图能力（true 且 apiKey 非空时生效）
     */
    private boolean enabled = false;

    /**
     * 生图服务商标识，用于前端展示与日志区分
     */
    private String provider = "rova";

    /**
     * OpenAI 兼容生图端点根地址（含 /v1）
     */
    private String baseUrl = "https://api.rova.chat/v1";

    /**
     * 生图服务 API 密钥（严禁写入日志或返回前端）
     */
    private String apiKey;

    /**
     * 默认生图模型名（留空时不下发 model 字段，由服务端选用默认模型）
     */
    private String model;

    /**
     * 默认出图尺寸（短视频竖屏常用 1024x1792）
     */
    private String defaultSize = "1024x1792";

    /**
     * 单次生图请求超时时间（毫秒，默认 240000ms）
     */
    private int timeoutMs = 240000;
}
