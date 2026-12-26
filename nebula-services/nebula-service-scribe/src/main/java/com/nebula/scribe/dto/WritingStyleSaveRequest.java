package com.nebula.scribe.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 保存作品文风与硬规则记忆请求体（L0）
 * 1. 配置叙事视角、语言基调、节奏断章规则、忌讳词红线及补充常驻约束
 * 2. 整表单覆盖语义，未传的可选字段按清空处理
 *
 * @date: 2026-12-26 18:05:00
 * @author xiangqian
 */
@Data
public class WritingStyleSaveRequest {

    /**
     * 叙事视角与人称规范（如：第三人称有限视角·紧跟主角）
     */
    @Size(max = 80, message = "叙事视角不能超过 80 字")
    private String pov;

    /**
     * 语言基调与文风要求
     */
    @Size(max = 300, message = "语言基调不能超过 300 字")
    private String tenseAndTone;

    /**
     * 节奏与章末断章规范
     */
    @Size(max = 300, message = "节奏规范不能超过 300 字")
    private String pacingRule;

    /**
     * 忌讳词与世界观红线列表
     */
    @Size(max = 30, message = "忌讳与红线条目最多 30 条")
    private List<@Size(max = 80, message = "单条红线不能超过 80 字") String> tabooRules;

    /**
     * 补充常驻写作提示词约束
     */
    @Size(max = 2000, message = "补充写作约束不能超过 2000 字")
    private String promptRules;
}
