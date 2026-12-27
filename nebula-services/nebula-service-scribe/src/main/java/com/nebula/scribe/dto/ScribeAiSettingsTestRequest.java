package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 测试写作台 AI 模型或对象存储连通性请求
 * 1. 继承保存请求字段，支持在表单未保存前直接发起临时参数探测
 * 2. 若表单密钥留空，后端自动读取当前作者已保存的加密密钥或系统默认密钥进行测试
 *
 * @date: 2026-12-27 19:32:00
 * @author xiangqian
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ScribeAiSettingsTestRequest extends ScribeAiSettingsSaveRequest {

    /**
     * 待测模块标识：llm 文本模型 / image AI生图 / storage 对象存储
     */
    @NotBlank(message = "测试目标（target）不能为空")
    private String target;
}
