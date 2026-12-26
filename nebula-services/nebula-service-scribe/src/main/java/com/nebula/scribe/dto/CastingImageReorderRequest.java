package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 定妆组内参考图顺序重排请求体
 * 1. 接收按期望顺序排列的参考图ID列表
 *
 * @date: 2026-12-26 17:23:00
 * @author xiangqian
 */
@Data
public class CastingImageReorderRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 按目标顺序排列的参考图ID列表
     */
    @NotEmpty(message = "图片ID列表不能为空")
    private List<Long> imageIds;
}
