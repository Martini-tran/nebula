package com.nebula.scribe.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 作品文风与硬规则记忆响应视图（L0）
 * 1. 展示作品常驻视角、语言基调、断章节奏、忌讳红线与补充写作提示词
 *
 * @date: 2026-12-26 18:08:00
 * @author xiangqian
 */
@Data
public class WritingStyleVO {

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 叙事视角与人称规范
     */
    private String pov;

    /**
     * 语言基调与文风要求
     */
    private String tenseAndTone;

    /**
     * 节奏与章末断章规范
     */
    private String pacingRule;

    /**
     * 忌讳词与世界观红线列表
     */
    private List<String> tabooRules;

    /**
     * 补充常驻写作提示词约束
     */
    private String promptRules;

    /**
     * 最近更新时间
     */
    private LocalDateTime updateTime;
}
