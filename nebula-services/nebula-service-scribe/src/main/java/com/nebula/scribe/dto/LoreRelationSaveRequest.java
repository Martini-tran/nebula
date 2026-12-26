package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 新建人物或设定关系边请求体
 * 1. 承载源节点、目标节点、关系标签、语义类别与补充说明
 * 2. 与前端 {@code LoreRelationSaveRequest} 字段保持一致
 *
 * @date: 2026-12-26 17:18:00
 * @author xiangqian
 */
@Data
public class LoreRelationSaveRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 源设定条目ID
     */
    @NotNull(message = "源节点不能为空")
    private Long sourceId;

    /**
     * 目标设定条目ID
     */
    @NotNull(message = "目标节点不能为空")
    private Long targetId;

    /**
     * 连线上的简短关系标签，如：旧识 / 师徒 / 佩带
     */
    @NotBlank(message = "关系标签不能为空")
    @Size(max = 60, message = "关系标签不能超过60个字符")
    private String label;

    /**
     * 关系语义类别：ally / rival / secret / belong / other
     */
    @NotBlank(message = "关系类别不能为空")
    private String category;

    /**
     * 关系补充说明与伏笔备注（可选）
     */
    @Size(max = 500, message = "补充说明不能超过500个字符")
    private String note;
}
