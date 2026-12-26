package com.nebula.scribe.service;

import java.util.List;
import java.util.Map;

/**
 * 写作台公共 AI 提示词模板服务接口
 * 1. 优先读取平台共享表 {@code ai_prompt}，未落库时无缝回退代码内置模板
 * 2. 面向站内 AI、生图工作流与 MCP（Codex 等）提供模板列表、渲染及安全回写（限定 {@code scribe.*} 前缀）
 *
 * @date: 2026-12-26 19:16:00
 * @author xiangqian
 */
public interface ScribePromptService {

    /**
     * 列出写作台可用的提示词模板（合并数据库 {@code ai_prompt} 与内置默认模板）
     *
     * @param prefix  可选编码前缀过滤（为空默认 {@code scribe.}）
     * @param keyword 可选关键词过滤（匹配编码、名称、备注或正文）
     * @return 模板摘要列表
     */
    List<Map<String, Object>> listTemplates(String prefix, String keyword);

    /**
     * 按编码获取单个提示词模板，并在传入变量时同步渲染输出
     *
     * @param promptCode 提示词编码
     * @param variables  可选模板变量映射
     * @return 模板详情及可选渲染文本
     */
    Map<String, Object> getAndRender(String promptCode, Map<String, Object> variables);

    /**
     * 新建或更新写作台提示词模板至共享表 {@code ai_prompt}
     *
     * @param promptCode 提示词编码（必须以 {@code scribe.} 开头）
     * @param name       模板名称
     * @param role       消息角色（system/user/assistant）
     * @param content    提示词正文（支持 {@code {{var}}} 占位符）
     * @param variables  变量声明列表（可为空）
     * @param remark     备注说明（可为空）
     * @return 保存后的模板信息
     */
    Map<String, Object> saveTemplate(String promptCode,
                                     String name,
                                     String role,
                                     String content,
                                     List<Map<String, Object>> variables,
                                     String remark);
}
