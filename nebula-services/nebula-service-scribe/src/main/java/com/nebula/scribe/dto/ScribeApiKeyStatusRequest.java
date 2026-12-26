package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 修改写作台 SK 启用/禁用状态请求体
 * 1. 仅支持切换 1（启用）与 0（禁用）两种状态
 *
 * @date: 2026-12-26 18:16:00
 * @author xiangqian
 */
@Data
public class ScribeApiKeyStatusRequest {

    /**
     * 目标状态：1启用、0禁用
     */
    @NotNull(message = "状态不能为空")
    private Integer status;
}
