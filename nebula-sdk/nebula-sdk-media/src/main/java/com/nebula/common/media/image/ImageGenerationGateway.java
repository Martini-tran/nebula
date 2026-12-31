package com.nebula.common.media.image;

import java.util.List;

/**
 * 公共 AI 生图网关扩展接口
 * 1. 解耦短剧定妆/分镜出图与电商商品首帧/场景出图业务与具体生图服务商协议
 * 2. 同时支持文生图（text-to-image）与参考图引导图生图（image-to-image）
 *
 * @date: 2026-12-31 09:56:00
 * @author xiangqian
 */
public interface ImageGenerationGateway {

    /**
     * 判断底层生图服务是否已配置并可调用
     *
     * @return true 表示已就绪
     */
    boolean isAvailable();

    /**
     * 获取当前生效的生图服务商标识
     *
     * @return 服务商名称
     */
    String provider();

    /**
     * 获取当前生效的默认出图尺寸
     *
     * @return 如 1024x1792
     */
    String defaultSize();

    /**
     * 发起一次同步生图请求
     *
     * @param command 生图指令参数
     * @return 归一化生图结果
     */
    GeneratedImage generate(ImageGenerationCommand command);

    /**
     * 生图网关入参指令
     * 1. 收敛提示词、目标尺寸、模型覆盖项以及可选参考图列表
     *
     * @param prompt          最终发往模型的完整正向提示词
     * @param size            目标像素尺寸（如 1024x1792）
     * @param model           可选模型覆盖名（为空则走默认配置）
     * @param referenceImages 可选参考图列表（DataURI 或 HTTP(S) URL；非空时走 /images/edits）
     * @date: 2026-12-31 09:56:00
     * @author xiangqian
     */
    record ImageGenerationCommand(
            /**
             * 最终发往模型的完整正向提示词
             */
            String prompt,
            /**
             * 目标像素尺寸（如 1024x1792）
             */
            String size,
            /**
             * 可选模型覆盖名
             */
            String model,
            /**
             * 可选参考图列表（DataURI 或 HTTP(S) URL）
             */
            List<String> referenceImages
    ) {
    }

    /**
     * 单次生图返回结果
     * 1. 统一返回可直接持久化并预览的图片 DataURI 及解析后的尺寸与耗时信息
     *
     * @param url           图片 DataURI 或可访问 URL
     * @param mimeType      图片 MIME 类型（如 image/jpeg、image/png）
     * @param width         图片宽度（像素，未知时可为空）
     * @param height        图片高度（像素，未知时可为空）
     * @param size          本次请求的尺寸规格
     * @param mode          生图模式（t2i 文生图 / i2i 参考图编辑）
     * @param model         实际使用的模型名（可为空）
     * @param revisedPrompt 服务端修订后的提示词（可为空）
     * @param costMs        本次外部生图耗时（毫秒）
     * @date: 2026-12-31 09:56:00
     * @author xiangqian
     */
    record GeneratedImage(
            /**
             * 图片 DataURI 或可访问 URL
             */
            String url,
            /**
             * 图片 MIME 类型
             */
            String mimeType,
            /**
             * 图片宽度（像素）
             */
            Integer width,
            /**
             * 图片高度（像素）
             */
            Integer height,
            /**
             * 本次请求的尺寸规格
             */
            String size,
            /**
             * 生图模式（t2i / i2i）
             */
            String mode,
            /**
             * 实际使用的模型名
             */
            String model,
            /**
             * 服务端修订后的提示词
             */
            String revisedPrompt,
            /**
             * 外部生图耗时（毫秒）
             */
            long costMs
    ) {
    }
}
