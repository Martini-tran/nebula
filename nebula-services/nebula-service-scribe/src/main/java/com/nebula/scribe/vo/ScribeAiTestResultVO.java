package com.nebula.scribe.vo;

import lombok.Data;

/**
 * 写作台 AI 模型或对象存储连通性测试结果视图
 * 1. 返回探测成败状态、耗时、面向用户的可读结论以及上游摘要信息
 *
 * @date: 2026-12-27 19:32:00
 * @author xiangqian
 */
@Data
public class ScribeAiTestResultVO {

    /**
     * 测试目标模块：llm / image / storage
     */
    private String target;

    /**
     * 连通性是否通过
     */
    private boolean ok;

    /**
     * 探测耗时（毫秒）
     */
    private long latencyMs;

    /**
     * 简明中文结论
     */
    private String message;

    /**
     * 补充诊断信息（如上游模型回复、HTTP 状态或存储桶检查结果）
     */
    private String detail;
}
