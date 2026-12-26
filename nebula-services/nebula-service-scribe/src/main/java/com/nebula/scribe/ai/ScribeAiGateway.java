package com.nebula.scribe.ai;

/**
 * 写作台大模型调用网关扩展接口
 * 1. 解耦写作辅助业务与底层模型客户端（默认桥接 {@code nebula-sdk-ai} 的 {@code AiService}）
 * 2. 支持未配置模型密钥时安全启动与优雅降级，并方便单测或后续多模型路由替换
 *
 * @date: 2026-12-26 18:18:00
 * @author xiangqian
 */
public interface ScribeAiGateway {

    /**
     * 判断底层大模型服务是否已配置并可用
     *
     * @return true 表示可发起模型推理，false 表示当前未启用站内模型
     */
    boolean isAvailable();

    /**
     * 发起一次同步对话补全调用
     *
     * @param systemPrompt 系统提示词（承载 4 层记忆与角色设定）
     * @param userPrompt   用户指令与待处理文本
     * @param temperature  采样温度（0.0~1.5）
     * @param maxTokens    最大输出 Token 数（可为空，走模型默认配置）
     * @return 模型补全结果
     */
    AiCompletion complete(String systemPrompt, String userPrompt, double temperature, Integer maxTokens);

    /**
     * 单次模型补全返回结构
     * 1. 统一收敛生成文本、消耗 Token 数与实际响应模型名
     *
     * @param content    模型生成的文本内容
     * @param tokensUsed 本次消耗总 Token 数（厂商未返回时可为空）
     * @param model      实际响应的模型名称（可为空）
     * @date: 2026-12-26 18:18:00
     * @author xiangqian
     */
    record AiCompletion(
            /**
             * 模型生成的文本内容
             */
            String content,
            /**
             * 本次消耗总 Token 数
             */
            Integer tokensUsed,
            /**
             * 实际响应的模型名称
             */
            String model
    ) {
    }
}
