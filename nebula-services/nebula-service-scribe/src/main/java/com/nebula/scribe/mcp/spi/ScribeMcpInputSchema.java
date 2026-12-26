package com.nebula.scribe.mcp.spi;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 写作台 MCP 工具入参 JSON Schema 构造器
 * 1. 支持字符串、数字ID、整型、数值、布尔、枚举、字符串数组、嵌套对象与对象数组等 Schema 声明
 * 2. 顶层默认开启 {@code additionalProperties=false}，避免大模型拼错参数名被静默忽略
 *
 * @date: 2026-12-26 17:45:00
 * @author xiangqian
 */
public final class ScribeMcpInputSchema {

    /**
     * 数字 ID 正则模式
     */
    private static final String ID_PATTERN = "^[0-9]+$";

    /**
     * 日期正则模式（YYYY-MM-DD）
     */
    private static final String DATE_PATTERN = "^[0-9]{4}-[0-9]{2}-[0-9]{2}$";

    /**
     * 对象属性映射表
     */
    private final Map<String, Object> properties = new LinkedHashMap<>();

    /**
     * 必填字段名列表
     */
    private final List<String> required = new ArrayList<>();

    /**
     * 是否禁止未声明的多余属性
     */
    private boolean strict = true;

    /**
     * 私有构造器，通过静态工厂 {@link #object()} 创建
     */
    private ScribeMcpInputSchema() {
    }

    /**
     * 创建一个新的对象类型 JSON Schema 构造器
     *
     * @return 构造器实例
     */
    public static ScribeMcpInputSchema object() {
        return new ScribeMcpInputSchema();
    }

    /**
     * 声明字符串属性
     *
     * @param name        属性名
     * @param description 属性说明
     * @return 当前构造器
     */
    public ScribeMcpInputSchema string(String name, String description) {
        return property(name, prop("string", description));
    }

    /**
     * 声明数字主键 ID 字符串属性（避免前端与大模型精度丢失）
     *
     * @param name        属性名
     * @param description 属性说明
     * @return 当前构造器
     */
    public ScribeMcpInputSchema id(String name, String description) {
        Map<String, Object> p = prop("string", description);
        p.put("pattern", ID_PATTERN);
        return property(name, p);
    }

    /**
     * 声明日期字符串属性（YYYY-MM-DD）
     *
     * @param name        属性名
     * @param description 属性说明
     * @return 当前构造器
     */
    public ScribeMcpInputSchema date(String name, String description) {
        Map<String, Object> p = prop("string", description + "（YYYY-MM-DD）");
        p.put("pattern", DATE_PATTERN);
        return property(name, p);
    }

    /**
     * 声明带上下界的整数属性
     *
     * @param name        属性名
     * @param description 属性说明
     * @param min         最小值（含）
     * @param max         最大值（含）
     * @return 当前构造器
     */
    public ScribeMcpInputSchema integer(String name, String description, int min, int max) {
        Map<String, Object> p = prop("integer", description);
        p.put("minimum", min);
        p.put("maximum", max);
        return property(name, p);
    }

    /**
     * 声明数值属性（支持小数，如语速或完播率）
     *
     * @param name        属性名
     * @param description 属性说明
     * @param min         最小值
     * @param max         最大值
     * @return 当前构造器
     */
    public ScribeMcpInputSchema number(String name, String description, double min, double max) {
        Map<String, Object> p = prop("number", description);
        p.put("minimum", min);
        p.put("maximum", max);
        return property(name, p);
    }

    /**
     * 声明布尔属性
     *
     * @param name        属性名
     * @param description 属性说明
     * @return 当前构造器
     */
    public ScribeMcpInputSchema bool(String name, String description) {
        return property(name, prop("boolean", description));
    }

    /**
     * 声明字符串枚举属性
     *
     * @param name        属性名
     * @param description 属性说明
     * @param values      合法枚举取值列表
     * @return 当前构造器
     */
    public ScribeMcpInputSchema oneOf(String name, String description, String... values) {
        Map<String, Object> p = prop("string", description);
        p.put("enum", List.of(values));
        return property(name, p);
    }

    /**
     * 声明字符串数组属性
     *
     * @param name        属性名
     * @param description 属性说明
     * @return 当前构造器
     */
    public ScribeMcpInputSchema strings(String name, String description) {
        Map<String, Object> p = prop("array", description);
        p.put("items", Map.of("type", "string"));
        return property(name, p);
    }

    /**
     * 声明数字 ID 字符串数组属性
     *
     * @param name        属性名
     * @param description 属性说明
     * @return 当前构造器
     */
    public ScribeMcpInputSchema ids(String name, String description) {
        Map<String, Object> p = prop("array", description);
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("type", "string");
        item.put("pattern", ID_PATTERN);
        p.put("items", item);
        return property(name, p);
    }

    /**
     * 声明整型数组属性
     *
     * @param name        属性名
     * @param description 属性说明
     * @return 当前构造器
     */
    public ScribeMcpInputSchema integers(String name, String description) {
        Map<String, Object> p = prop("array", description);
        p.put("items", Map.of("type", "integer"));
        return property(name, p);
    }

    /**
     * 声明嵌套对象属性
     *
     * @param name        属性名
     * @param description 属性说明
     * @param child       子对象 Schema 构造器
     * @return 当前构造器
     */
    public ScribeMcpInputSchema nestedObject(String name, String description, ScribeMcpInputSchema child) {
        Map<String, Object> built = new LinkedHashMap<>(child.build());
        built.put("description", description);
        return property(name, built);
    }

    /**
     * 声明对象数组属性
     *
     * @param name        属性名
     * @param description 属性说明
     * @param itemSchema  数组元素对象 Schema 构造器
     * @return 当前构造器
     */
    public ScribeMcpInputSchema arrayOfObjects(String name, String description, ScribeMcpInputSchema itemSchema) {
        Map<String, Object> p = prop("array", description);
        p.put("items", itemSchema.build());
        return property(name, p);
    }

    /**
     * 允许嵌套复合上传对象携带弹性扩展属性
     *
     * @return 当前构造器
     */
    public ScribeMcpInputSchema allowAdditionalProperties() {
        this.strict = false;
        return this;
    }

    /**
     * 声明必填属性名称列表
     *
     * @param names 必填属性名
     * @return 当前构造器
     */
    public ScribeMcpInputSchema required(String... names) {
        required.addAll(List.of(names));
        return this;
    }

    /**
     * 构建最终的 JSON Schema Map 结构
     *
     * @return JSON Schema 对象映射
     */
    public Map<String, Object> build() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        if (!required.isEmpty()) {
            schema.put("required", List.copyOf(required));
        }
        schema.put("additionalProperties", !strict);
        return schema;
    }

    /**
     * 写入单个属性定义
     *
     * @param name 属性名
     * @param p    属性 Schema Map
     * @return 当前构造器
     */
    private ScribeMcpInputSchema property(String name, Map<String, Object> p) {
        properties.put(name, p);
        return this;
    }

    /**
     * 构造基础属性映射
     *
     * @param type        JSON Schema 类型名
     * @param description 属性说明
     * @return 属性 Map
     */
    private static Map<String, Object> prop(String type, String description) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("type", type);
        p.put("description", description);
        return p;
    }
}
