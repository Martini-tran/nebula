package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 追加灵感孵化追记请求对象
 * 1. 记录作者补充思考或外部追问，支持追加时顺带推进一级成熟度
 *
 * @date: 2026-12-31 15:40:00
 * @author xiangqian
 */
@Data
public class IdeaNoteAppendRequest {

    /**
     * 来源角色：user（默认）或 ai_prompt
     */
    private String role;

    /**
     * 追记正文
     */
    @NotBlank(message = "记录内容不能为空")
    @Size(max = 5000, message = "单条记录不能超过 5000 个字符")
    private String content;

    /**
     * 追加后是否自动推进一级成熟度（默认 false）
     */
    private Boolean autoAdvance;
}
