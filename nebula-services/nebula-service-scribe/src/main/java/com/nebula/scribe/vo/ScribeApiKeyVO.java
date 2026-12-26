package com.nebula.scribe.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 写作台 SK（API Key）列表响应视图
 * 1. 仅返回首尾脱敏掩码 {@code keyMask}，绝不在列表接口暴露明文密钥
 * 2. 展示启用状态、是否已过期、授权范围与创建时间
 *
 * @date: 2026-12-26 18:16:00
 * @author xiangqian
 */
@Data
public class ScribeApiKeyVO {

    /**
     * 密钥主键ID（字符串序列化形式，避免前端雪花ID精度丢失）
     */
    private String id;

    /**
     * 密钥名称
     */
    private String name;

    /**
     * 首尾脱敏后的密钥掩码
     */
    private String keyMask;

    /**
     * 绑定的写作台 Scope 列表
     */
    private List<String> scopes;

    /**
     * 过期时间（空表示永不过期）
     */
    private LocalDateTime expireTime;

    /**
     * 是否已过期
     */
    private Boolean expired;

    /**
     * 状态：1启用、0禁用
     */
    private Integer status;

    /**
     * 备注说明
     */
    private String remark;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;
}
