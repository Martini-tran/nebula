package com.nebula.scribe.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 更新组内单张参考图元信息请求体
 * 1. 支持修改镜头视角、标题、备注及切换主参考图（Anchor）标记
 *
 * @date: 2026-12-26 17:23:00
 * @author xiangqian
 */
@Data
public class CastingImageUpdateRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 镜头视角角色编码（非空时更新）
     */
    private String role;

    /**
     * 图片标题（非空时更新，传入空串清空）
     */
    @Size(max = 80, message = "图片标题不能超过80个字符")
    private String label;

    /**
     * 生视频用途备注（非空时更新，传入空串清空）
     */
    @Size(max = 400, message = "图片备注不能超过400个字符")
    private String note;

    /**
     * 是否设为本组主参考图
     */
    private Boolean isPrimary;
}
