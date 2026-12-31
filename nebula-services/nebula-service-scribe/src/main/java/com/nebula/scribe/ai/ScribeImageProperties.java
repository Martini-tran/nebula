package com.nebula.scribe.ai;

import com.nebula.common.media.image.MediaImageProperties;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 写作台站内 AI 生图配置属性
 * 1. 继承公共 {@link MediaImageProperties} 并绑定 {@code nebula.scribe.image.*} 配置前缀，保持历史部署配置完全兼容
 * 2. 默认关闭，生产与本地环境均通过环境变量或本地覆盖配置注入密钥，避免硬编码泄露
 *
 * @date: 2026-12-26 19:02:00
 * @author xiangqian
 */
@Data
@EqualsAndHashCode(callSuper = true)
@ConfigurationProperties(prefix = "nebula.scribe.image")
public class ScribeImageProperties extends MediaImageProperties {
}
