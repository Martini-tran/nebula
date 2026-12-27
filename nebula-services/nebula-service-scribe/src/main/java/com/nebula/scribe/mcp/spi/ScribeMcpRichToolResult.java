package com.nebula.scribe.mcp.spi;

import java.util.List;

/**
 * 写作台 MCP 富媒体工具返回封装（文本 JSON + 多模态缩略图 ImageContent）
 * 1. 当工具需要同时返回结构化 JSON 元数据与可供多模态大模型直接审阅的压缩缩略图时返回该对象
 * 2. {@code ScribeMcpToolRegistry} 会先写入 JSON 文本块，再按顺序写入「图注 TextContent + ImageContent」配对内容
 *
 * @param data   结构化业务数据（将被序列化为 JSON 文本）
 * @param images 附带的多模态预览图列表（可为空）
 * @date: 2026-12-27 23:06:00
 * @author xiangqian
 */
public record ScribeMcpRichToolResult(
        /**
         * 结构化业务返回对象
         */
        Object data,
        /**
         * 附带的多模态预览图列表
         */
        List<PreviewImage> images
) {

    /**
     * 单张多模态预览图条目
     * 1. 携带面向大模型的定位图注（包含 ID、序号、是否主图等）与压缩后的 Base64 图像字节
     *
     * @param caption    图片定位说明（输出在图片之前，确保大模型准确对应 ID）
     * @param mimeType   图片 MIME 类型（通常为 {@code image/jpeg}）
     * @param base64Data 纯 Base64 图像数据（不含 {@code data:...;base64,} 前缀）
     * @date: 2026-12-27 23:06:00
     * @author xiangqian
     */
    public record PreviewImage(
            /**
             * 图片定位图注
             */
            String caption,
            /**
             * 图片 MIME 类型
             */
            String mimeType,
            /**
             * 纯 Base64 图像内容
             */
            String base64Data
    ) {
    }
}
