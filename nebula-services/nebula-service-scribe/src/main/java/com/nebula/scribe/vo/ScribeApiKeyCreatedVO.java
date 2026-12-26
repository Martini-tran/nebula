package com.nebula.scribe.vo;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 写作台 SK 创建成功一次性响应视图
 * 1. 仅在创建成功当次返回明文 {@code apiKey} 供作者立即复制配置到 MCP 客户端
 * 2. 后续查询仅返回脱敏掩码
 *
 * @date: 2026-12-26 18:16:00
 * @author xiangqian
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ScribeApiKeyCreatedVO extends ScribeApiKeyVO {

    /**
     * 明文 SK（仅创建当次返回，请妥善保存）
     */
    private String apiKey;
}
