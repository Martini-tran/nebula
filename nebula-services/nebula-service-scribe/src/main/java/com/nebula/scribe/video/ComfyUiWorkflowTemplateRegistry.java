package com.nebula.scribe.video;

import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.exception.BizException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 标准化 ComfyUI Workflow JSON 模板注册中心与参数编译器
 * 1. 从 classpath 加载 {@code wf_depth_keyframe}、{@code wf_i2v_first_last} 与 {@code wf_v2v_depth_ref} 3 套模板
 * 2. 提供安全的 JSON 字符串转义替换与模板元数据查询，确保编译后 JSON 始终合法可导入 ComfyUI 执行
 *
 * @date: 2026-12-31 19:58:00
 * @author xiangqian
 */
@Slf4j
@Component
public class ComfyUiWorkflowTemplateRegistry {

    /**
     * 模板编码：Blender 第 1 帧深度图对齐生成电影级首帧
     */
    public static final String WF_DEPTH_KEYFRAME = "wf_depth_keyframe";

    /**
     * 模板编码：Wan 首尾帧双锚点控速视频生成
     */
    public static final String WF_I2V_FIRST_LAST = "wf_i2v_first_last";

    /**
     * 模板编码：Wan + VACE 3D 深度视频强控与定妆锁脸重绘
     */
    public static final String WF_V2V_DEPTH_REF = "wf_v2v_depth_ref";

    /**
     * Jackson JSON 序列化器（用于字符串安全转义与校验）
     */
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * 模板元信息与资源路径有序索引
     */
    private final Map<String, WorkflowTemplateMeta> templates = new LinkedHashMap<>();

    /**
     * 初始化并注册 3 套标准 ComfyUI 工作流模板
     */
    public ComfyUiWorkflowTemplateRegistry() {
        register(new WorkflowTemplateMeta(
                WF_V2V_DEPTH_REF,
                "3D Depth 深度强控 + 锁脸重绘（Wan VACE）",
                "v2v_depth_control",
                "comfyui/wf_v2v_depth_ref.json",
                "video",
                List.of("startFrameUrl", "depthVideoUrl", "castingFaceUrls"),
                "适用轨道行车、大运镜与高控空间镜头：以 Blender 深度视频锁定 3D 轨迹，并透传主角定妆正脸防跑脸。"
        ));
        register(new WorkflowTemplateMeta(
                WF_I2V_FIRST_LAST,
                "首尾帧双锚点控速过渡（Wan FLF2V）",
                "first_last_frame",
                "comfyui/wf_i2v_first_last.json",
                "video",
                List.of("startFrameUrl", "endFrameUrl"),
                "适用常规连贯运动镜头：以首帧与基于首帧 I2I 生成的一致尾帧锁死起止构图，大幅降低运动漂移。"
        ));
        register(new WorkflowTemplateMeta(
                WF_DEPTH_KEYFRAME,
                "3D 首帧深度图对齐生成电影首帧（Flux Depth）",
                "depth_keyframe",
                "comfyui/wf_depth_keyframe.json",
                "image",
                List.of("depthFrame0Url", "castingFaceUrls"),
                "根据 Blender 第 1 帧深度图生成像素级边缘对齐的电影级首帧，供后续 Depth 视频重绘复用。"
        ));
    }

    /**
     * 获取全部已注册模板元信息列表
     *
     * @return 模板元数据列表
     */
    public List<WorkflowTemplateMeta> listTemplates() {
        return List.copyOf(templates.values());
    }

    /**
     * 根据编码查询模板元信息，不存在时抛出 400 异常
     *
     * @param workflowCode 模板编码
     * @return 模板元数据
     */
    public WorkflowTemplateMeta requireTemplate(String workflowCode) {
        if (!StringUtils.hasText(workflowCode)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "工作流模板编码不能为空");
        }
        WorkflowTemplateMeta meta = templates.get(workflowCode.trim());
        if (meta == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "不支持的工作流模板：" + workflowCode);
        }
        return meta;
    }

    /**
     * 按生成模式自动推导推荐工作流模板编码
     *
     * @param mode 生成模式
     * @return 推荐模板编码
     */
    public String resolveWorkflowCodeByMode(String mode) {
        if (!StringUtils.hasText(mode)) {
            return WF_I2V_FIRST_LAST;
        }
        return switch (mode.trim()) {
            case "depth_keyframe" -> WF_DEPTH_KEYFRAME;
            case "v2v_depth_control" -> WF_V2V_DEPTH_REF;
            default -> WF_I2V_FIRST_LAST;
        };
    }

    /**
     * 读取模板原文并注入所有动态变量，生成可直接投喂 ComfyUI API 的合法 JSON
     *
     * @param workflowCode  模板编码
     * @param stringVars    字符串占位符映射（会自动执行 JSON 安全转义）
     * @param numericVars   数值占位符映射（按数字原样写入）
     * @return 编译后的合法 JSON 字符串
     */
    public String compile(String workflowCode,
                          Map<String, String> stringVars,
                          Map<String, Number> numericVars) {
        WorkflowTemplateMeta meta = requireTemplate(workflowCode);
        String raw = loadRawTemplate(meta.classpathLocation());
        String compiled = raw;

        if (stringVars != null) {
            for (Map.Entry<String, String> entry : stringVars.entrySet()) {
                String token = "{{" + entry.getKey() + "}}";
                String escaped = escapeJsonInnerString(entry.getValue());
                compiled = compiled.replace(token, escaped);
            }
        }
        if (numericVars != null) {
            for (Map.Entry<String, Number> entry : numericVars.entrySet()) {
                String token = "{{" + entry.getKey() + "}}";
                Number val = entry.getValue();
                String numStr = val == null ? "0" : formatNumber(val);
                compiled = compiled.replace(token, numStr);
            }
        }

        // 校验编译结果是否为合法 JSON，避免占位符遗漏或转义错误
        try {
            JSON.readTree(compiled);
        } catch (JacksonException e) {
            log.error("编译 ComfyUI 工作流 JSON 校验失败, workflowCode={}", workflowCode, e);
            throw new BizException("编译 ComfyUI 工作流模板失败");
        }
        return compiled;
    }

    /**
     * 注册单套工作流模板
     *
     * @param meta 模板元信息
     */
    private void register(WorkflowTemplateMeta meta) {
        templates.put(meta.code(), meta);
    }

    /**
     * 从 classpath 读取模板 UTF-8 原文
     *
     * @param location 类路径位置
     * @return JSON 模板原文
     */
    private String loadRawTemplate(String location) {
        ClassPathResource resource = new ClassPathResource(location);
        if (!resource.exists()) {
            throw new BizException("找不到 ComfyUI 模板文件：" + location);
        }
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            log.error("读取 ComfyUI 模板文件失败: {}", location, e);
            throw new BizException("读取 ComfyUI 模板文件失败");
        }
    }

    /**
     * 对字符串进行 JSON 内部内容转义（剥离外层双引号），安全嵌入模板引号内
     *
     * @param raw 原始文本
     * @return 转义后的内部字符串
     */
    private static String escapeJsonInnerString(String raw) {
        String safe = raw == null ? "" : raw;
        try {
            String quoted = JSON.writeValueAsString(safe);
            return quoted.substring(1, quoted.length() - 1);
        } catch (JacksonException e) {
            return safe.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
        }
    }

    /**
     * 规范化数字输出（浮点保留最多两位有效小数，整数原样输出）
     *
     * @param val 数值对象
     * @return 字符串表示
     */
    private static String formatNumber(Number val) {
        if (val instanceof Integer || val instanceof Long) {
            return String.valueOf(val);
        }
        return String.format(Locale.ROOT, "%.2f", val.doubleValue());
    }

    /**
     * ComfyUI 工作流模板元数据记录
     * 1. 描述模板编码、名称、适用模式、输出类型及所需输入槽位清单
     *
     * @param code              模板唯一编码
     * @param label             中文展示名称
     * @param mode              对应生成模式编码
     * @param classpathLocation classpath 模板文件路径
     * @param outputMediaKind   产出媒体类型：video / image
     * @param requiredInputs    推荐/必需输入字段说明
     * @param description       适用场景与防漂移说明
     * @date: 2026-12-31 19:58:00
     * @author xiangqian
     */
    public record WorkflowTemplateMeta(
            /**
             * 模板唯一编码
             */
            String code,
            /**
             * 中文展示名称
             */
            String label,
            /**
             * 对应生成模式编码
             */
            String mode,
            /**
             * classpath 模板文件路径
             */
            String classpathLocation,
            /**
             * 产出媒体类型：video / image
             */
            String outputMediaKind,
            /**
             * 推荐或必需输入槽位清单
             */
            List<String> requiredInputs,
            /**
             * 适用场景说明
             */
            String description
    ) {
    }
}
