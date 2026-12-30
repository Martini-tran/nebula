package com.nebula.scribe.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 字符串数组列（标签、主角名、别名）的 JSON 读写
 */
@Slf4j
public final class JsonLists {

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
    };

    private static final TypeReference<List<Long>> LONG_LIST = new TypeReference<>() {
    };

    private static final TypeReference<List<Integer>> INT_LIST = new TypeReference<>() {
    };

    /**
     * 只读写字符串数组，不需要全局 Jackson 配置；
     * 容器里有多个 JsonMapper（含 redisJsonMapper），按类型注入会歧义，故自持一个。
     */
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private JsonLists() {
    }

    /**
     * 去空白、去重后序列化；空列表存 null，避免库里出现大量 "[]"
     */
    public static String write(List<String> values) {
        List<String> cleaned = clean(values);
        return cleaned.isEmpty() ? null : JSON.writeValueAsString(cleaned);
    }

    /**
     * 解析失败按空列表处理，不让一行脏数据拖垮整页
     */
    public static List<String> read(String json) {
        if (!StringUtils.hasText(json)) {
            return Collections.emptyList();
        }
        try {
            return JSON.readValue(json, STRING_LIST);
        } catch (JacksonException e) {
            log.warn("JSON 数组字段解析失败，按空处理: {}", json);
            return Collections.emptyList();
        }
    }

    /**
     * 去 null、去首尾空白、去空串、去重，保持原顺序
     */
    public static List<String> clean(List<String> values) {
        if (values == null) {
            return Collections.emptyList();
        }
        return values.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .toList();
    }

    /**
     * 清理并序列化 Long 型 ID 列表；空列表存 null，避免库里出现大量 "[]"
     *
     * @param values 原始 ID 列表
     * @return JSON 数组文本，无有效元素时返回 null
     */
    public static String writeLongs(List<Long> values) {
        List<Long> cleaned = cleanLongs(values);
        return cleaned.isEmpty() ? null : JSON.writeValueAsString(cleaned);
    }

    /**
     * 反序列化 Long 型 ID 数组，解析失败按空列表降级处理
     *
     * @param json JSON 数组文本
     * @return 去空后的 ID 列表
     */
    public static List<Long> readLongs(String json) {
        if (!StringUtils.hasText(json)) {
            return Collections.emptyList();
        }
        try {
            return cleanLongs(JSON.readValue(json, LONG_LIST));
        } catch (JacksonException e) {
            log.warn("JSON 长整型数组字段解析失败，按空处理");
            return Collections.emptyList();
        }
    }

    /**
     * 过滤 null 并去重，保持原顺序
     *
     * @param values 原始 Long 列表
     * @return 清洗后的不可变列表
     */
    public static List<Long> cleanLongs(List<Long> values) {
        if (values == null) {
            return Collections.emptyList();
        }
        return values.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    /**
     * 清理并序列化整型列表（如正文段落序号）；空列表存 null
     *
     * @param values 原始整型列表
     * @return JSON 数组文本，无有效元素时返回 null
     */
    public static String writeInts(List<Integer> values) {
        List<Integer> cleaned = cleanInts(values);
        return cleaned.isEmpty() ? null : JSON.writeValueAsString(cleaned);
    }

    /**
     * 反序列化整型数组，解析失败按空列表降级处理
     *
     * @param json JSON 数组文本
     * @return 去空去重后的整型列表
     */
    public static List<Integer> readInts(String json) {
        if (!StringUtils.hasText(json)) {
            return Collections.emptyList();
        }
        try {
            return cleanInts(JSON.readValue(json, INT_LIST));
        } catch (JacksonException e) {
            log.warn("JSON 整型数组字段解析失败，按空处理");
            return Collections.emptyList();
        }
    }

    /**
     * 过滤 null 及非正整数并去重，保持原顺序
     *
     * @param values 原始整型列表
     * @return 清洗后的不可变列表
     */
    public static List<Integer> cleanInts(List<Integer> values) {
        if (values == null) {
            return Collections.emptyList();
        }
        return values.stream()
                .filter(v -> v != null && v > 0)
                .distinct()
                .toList();
    }

    /**
     * 序列化任意对象列表为 JSON 文本；空列表存 null
     *
     * @param values 对象列表
     * @param <T>    列表元素类型
     * @return JSON 数组文本，空列表返回 null
     */
    public static <T> String writeObjects(List<T> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        return JSON.writeValueAsString(values);
    }

    /**
     * 按目标类型反序列化对象数组，解析失败按空列表降级处理
     *
     * @param json    JSON 数组文本
     * @param typeRef Jackson 目标泛型引用
     * @param <T>     列表元素类型
     * @return 解析结果列表，空或异常时返回空列表
     */
    public static <T> List<T> readObjects(String json, TypeReference<List<T>> typeRef) {
        if (!StringUtils.hasText(json)) {
            return Collections.emptyList();
        }
        try {
            List<T> parsed = JSON.readValue(json, typeRef);
            return parsed != null ? parsed : Collections.emptyList();
        } catch (JacksonException e) {
            log.warn("JSON 对象数组字段解析失败，按空处理");
            return Collections.emptyList();
        }
    }

    /**
     * 序列化单个对象为 JSON 文本，空对象返回 null
     *
     * @param value 待序列化对象
     * @return JSON 文本或 null
     */
    public static String writeObject(Object value) {
        if (value == null) {
            return null;
        }
        return JSON.writeValueAsString(value);
    }

    /**
     * 按目标类型反序列化单个 JSON 对象，解析失败按 null 降级处理
     *
     * @param json JSON 对象文本
     * @param type 目标类型
     * @param <T>  返回值类型
     * @return 解析结果或 null
     */
    public static <T> T readObject(String json, Class<T> type) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return JSON.readValue(json, type);
        } catch (JacksonException e) {
            log.warn("JSON 对象字段解析失败，按空处理");
            return null;
        }
    }
}
