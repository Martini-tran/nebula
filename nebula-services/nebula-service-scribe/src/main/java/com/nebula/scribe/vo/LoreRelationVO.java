package com.nebula.scribe.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 人物与设定关系边响应视图对象
 * 1. 供人物关系图谱与设定全图谱渲染有向关系边
 * 2. 字段命名与前端 {@code LoreRelation} 严格一致
 *
 * @date: 2026-12-26 17:18:00
 * @author xiangqian
 */
@Data
public class LoreRelationVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 关系边主键ID
     */
    private Long id;

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 源设定条目ID
     */
    private Long sourceId;

    /**
     * 目标设定条目ID
     */
    private Long targetId;

    /**
     * 连线简短关系标签
     */
    private String label;

    /**
     * 关系语义类别：ally / rival / secret / belong / other
     */
    private String category;

    /**
     * 关系补充说明
     */
    private String note;

    /**
     * 最后更新时间
     */
    private LocalDateTime updateTime;
}
