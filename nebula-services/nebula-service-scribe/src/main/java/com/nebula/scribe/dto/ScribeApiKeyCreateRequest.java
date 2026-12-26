package com.nebula.scribe.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 作者自助创建写作台 SK（API Key）请求体
 * 1. 指定密钥名称、可选有效天数、备注及预留写作台 Scope 列表
 * 2. Scope 仅允许在写作台白名单 {@code scribe:*} 内选择，留空默认授予全部 4 项写作台 Scope
 *
 * @date: 2026-12-26 18:16:00
 * @author xiangqian
 */
@Data
public class ScribeApiKeyCreateRequest {

    /**
     * 密钥用途名称，如：本地 Claude Code 写作机
     */
    @NotBlank(message = "密钥名称不能为空")
    @Size(max = 100, message = "密钥名称不能超过 100 字")
    private String name;

    /**
     * 可选有效天数（空表示永不过期，范围 1~3650 天）
     */
    @Min(value = 1, message = "有效天数不能小于 1 天")
    @Max(value = 3650, message = "有效天数不能超过 3650 天")
    private Integer expireDays;

    /**
     * 可选写作台 Scope 列表（留空默认授予全部写作台 Scope）
     */
    private List<String> scopes;

    /**
     * 备注说明
     */
    @Size(max = 500, message = "备注不能超过 500 字")
    private String remark;
}
