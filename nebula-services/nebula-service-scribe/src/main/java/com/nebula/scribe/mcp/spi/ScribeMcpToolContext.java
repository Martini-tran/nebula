package com.nebula.scribe.mcp.spi;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 写作台 MCP 工具公共执行上下文
 * 1. 为所有 {@link ScribeMcpToolProvider} 实现提供统一的对象转换、Bean Validation 校验与 JSON 序列化能力
 * 2. 暴露 {@link ScribeMcpAccessGuard} 供跨模块复合工具按需做动态权限检查
 *
 * @date: 2026-12-26 17:45:00
 * @author xiangqian
 */
@Component
@RequiredArgsConstructor
public class ScribeMcpToolContext {

    /**
     * 应用级 JsonMapper（与 REST 接口保持一致的 ID 字符串与日期格式）
     */
    private final JsonMapper jsonMapper;

    /**
     * Jakarta Bean Validation 校验器
     */
    private final Validator validator;

    /**
     * 访问控制守卫接口
     */
    private final ScribeMcpAccessGuard accessGuard;

    /**
     * 将 Map 或原始对象转换为目标 DTO 类型，并执行 Bean Validation 校验
     *
     * @param source 原始输入对象
     * @param type   目标 DTO 类
     * @param <T>    DTO 泛型
     * @return 校验通过的 DTO 实例
     */
    public <T> T convertAndValidate(Object source, Class<T> type) {
        T target = jsonMapper.convertValue(source, type);
        validate(target);
        return target;
    }

    /**
     * 对已构造好的 DTO 执行 Bean Validation 校验，失败抛出 {@link IllegalArgumentException}
     *
     * @param bean 待校验对象
     * @param <T>  对象类型
     */
    public <T> void validate(T bean) {
        Set<ConstraintViolation<T>> violations = validator.validate(bean);
        if (!violations.isEmpty()) {
            String message = violations.stream()
                    .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                    .collect(Collectors.joining("；"));
            throw new IllegalArgumentException(message);
        }
    }

    /**
     * 将业务返回结果序列化为 JSON 文本
     *
     * @param result 业务返回值
     * @return JSON 文本
     */
    public String toJson(Object result) {
        if (result == null) {
            return "null";
        }
        return jsonMapper.writeValueAsString(result);
    }

    /**
     * 返回当前装配的访问守卫，供跨模块导入工具做动态校验
     *
     * @return 访问守卫实例
     */
    public ScribeMcpAccessGuard accessGuard() {
        return accessGuard;
    }

    /**
     * 从参数映射中按给定结构转换为目标 DTO（用于复杂嵌套字段）
     *
     * @param args 原始参数 Map
     * @param type 目标类型
     * @param <T>  目标泛型
     * @return 转换结果
     */
    public <T> T convert(Map<String, Object> args, Class<T> type) {
        return jsonMapper.convertValue(args, type);
    }
}
