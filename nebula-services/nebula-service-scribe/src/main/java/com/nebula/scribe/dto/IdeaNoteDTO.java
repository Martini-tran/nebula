package com.nebula.scribe.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 灵感孵化追记与 AI 追问项数据结构
 * 1. 以 JSON 对象数组形式存储在 {@code scribe_idea.notes} 字段中
 * 2. 记录单条追问或作者补充的角色、正文与时间
 *
 * @date: 2026-12-31 15:39:00
 * @author xiangqian
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class IdeaNoteDTO {

    /**
     * 追记唯一标识
     */
    private String id;

    /**
     * 记录来源角色取值：user 作者补充、ai_prompt AI 追问
     */
    private String role;

    /**
     * 追记或追问正文
     */
    private String content;

    /**
     * 记录创建时间（ISO-8601 字符串）
     */
    private String createTime;
}
