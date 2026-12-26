package com.nebula.scribe.mcp.spi;

import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 写作台 MCP 工具调用入参读取器
 * 1. 提供按类型安全提取字符串、主键ID、整数、小数、布尔、列表与嵌套对象的方法
 * 2. 格式异常统一抛出 {@link IllegalArgumentException}，由注册中心转换为模型可读的工具错误
 *
 * @date: 2026-12-26 17:45:00
 * @author xiangqian
 */
public final class ScribeMcpToolArgs {

    /**
     * 原始参数映射表
     */
    private final Map<String, Object> values;

    /**
     * 使用原始参数映射构造读取器
     *
     * @param values 协议传入的参数 Map（可为 null）
     */
    public ScribeMcpToolArgs(Map<String, Object> values) {
        this.values = values == null ? Map.of() : values;
    }

    /**
     * 返回底层原始参数只读视图
     *
     * @return 原始参数 Map
     */
    public Map<String, Object> raw() {
        return Collections.unmodifiableMap(values);
    }

    /**
     * 判断参数中是否显式包含指定键
     *
     * @param name 参数名
     * @return 是否包含
     */
    public boolean has(String name) {
        return values.containsKey(name);
    }

    /**
     * 读取可选字符串参数
     *
     * @param name 参数名
     * @return 字符串值或 null
     */
    public String string(String name) {
        Object value = values.get(name);
        return value == null ? null : String.valueOf(value);
    }

    /**
     * 读取必填非空字符串参数
     *
     * @param name 参数名
     * @return 非空字符串
     */
    public String requiredString(String name) {
        String value = string(name);
        if (!StringUtils.hasText(value)) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
        return value;
    }

    /**
     * 读取必填数字主键 ID
     *
     * @param name 参数名
     * @return 主键 Long 值
     */
    public Long id(String name) {
        Long value = optionalId(name);
        if (value == null) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
        return value;
    }

    /**
     * 读取可选数字主键 ID
     *
     * @param name 参数名
     * @return 主键 Long 值或 null
     */
    public Long optionalId(String name) {
        Object raw = values.get(name);
        if (raw == null) {
            return null;
        }
        if (raw instanceof Number number) {
            return number.longValue();
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Long.valueOf(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " 应为数字 ID: " + text);
        }
    }

    /**
     * 读取可选整型参数
     *
     * @param name 参数名
     * @return 整数值或 null
     */
    public Integer optionalInt(String name) {
        Object raw = values.get(name);
        if (raw == null) {
            return null;
        }
        if (raw instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.valueOf(String.valueOf(raw).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " 应为整数: " + raw);
        }
    }

    /**
     * 读取可选十进制小数参数
     *
     * @param name 参数名
     * @return BigDecimal 或 null
     */
    public BigDecimal optionalDecimal(String name) {
        Object raw = values.get(name);
        if (raw == null) {
            return null;
        }
        try {
            return new BigDecimal(String.valueOf(raw).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " 应为合法数值: " + raw);
        }
    }

    /**
     * 读取布尔参数，未传入时返回默认值
     *
     * @param name         参数名
     * @param defaultValue 缺省值
     * @return 布尔结果
     */
    public boolean bool(String name, boolean defaultValue) {
        Object raw = values.get(name);
        if (raw == null) {
            return defaultValue;
        }
        return raw instanceof Boolean b ? b : Boolean.parseBoolean(String.valueOf(raw));
    }

    /**
     * 读取可选布尔参数
     *
     * @param name 参数名
     * @return Boolean 或 null
     */
    public Boolean optionalBool(String name) {
        Object raw = values.get(name);
        if (raw == null) {
            return null;
        }
        return raw instanceof Boolean b ? b : Boolean.parseBoolean(String.valueOf(raw));
    }

    /**
     * 读取字符串列表参数（未传返回 null，传空数组返回空列表）
     *
     * @param name 参数名
     * @return 字符串列表或 null
     */
    public List<String> stringList(String name) {
        Object raw = values.get(name);
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof Collection<?> col)) {
            throw new IllegalArgumentException(name + " 应为数组");
        }
        List<String> result = new ArrayList<>(col.size());
        for (Object item : col) {
            if (item != null) {
                result.add(String.valueOf(item));
            }
        }
        return result;
    }

    /**
     * 读取 Long 主键列表参数（未传返回 null）
     *
     * @param name 参数名
     * @return Long 列表或 null
     */
    public List<Long> idList(String name) {
        Object raw = values.get(name);
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof Collection<?> col)) {
            throw new IllegalArgumentException(name + " 应为 ID 数组");
        }
        List<Long> result = new ArrayList<>(col.size());
        for (Object item : col) {
            if (item == null) {
                continue;
            }
            if (item instanceof Number number) {
                result.add(number.longValue());
            } else {
                String text = String.valueOf(item).trim();
                if (!text.isEmpty()) {
                    try {
                        result.add(Long.valueOf(text));
                    } catch (NumberFormatException e) {
                        throw new IllegalArgumentException(name + " 包含非法数字 ID: " + text);
                    }
                }
            }
        }
        return result;
    }

    /**
     * 读取指定字段子集映射（用于局部 DTO 转换）
     *
     * @param names 待提取字段名集合
     * @return 仅包含已出现键的新 Map
     */
    public Map<String, Object> pick(Collection<String> names) {
        Map<String, Object> picked = new LinkedHashMap<>();
        for (String name : names) {
            if (values.containsKey(name)) {
                picked.put(name, values.get(name));
            }
        }
        return picked;
    }
}
