package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 保存人物或关键实体最新状态快照请求体（L2）
 * 1. 记录某设定条目截至指定章节的当前位置、伤势/修为/完好度、持有物品、目标与秘密知情边界
 *
 * @date: 2026-12-26 18:05:00
 * @author xiangqian
 */
@Data
public class EntityStateSaveRequest {

    /**
     * 截至哪一章的状态快照（可选）
     */
    private Long asOfChapterId;

    /**
     * 当前所在位置或归属地
     */
    @Size(max = 120, message = "当前位置不能超过 120 字")
    private String currentLocation;

    /**
     * 当前最新核心状态描述
     */
    @NotBlank(message = "当前状态描述不能为空")
    @Size(max = 500, message = "当前状态描述不能超过 500 字")
    private String statusSummary;

    /**
     * 当前持有关键物品或线索列表
     */
    @Size(max = 20, message = "持有物品最多 20 项")
    private List<@Size(max = 80, message = "单件物品描述不能超过 80 字") String> possessions;

    /**
     * 当前阶段核心目标或动机
     */
    @Size(max = 400, message = "当前目标不能超过 400 字")
    private String activeGoals;

    /**
     * 已知或未知的关键秘密边界
     */
    @Size(max = 500, message = "秘密知情边界不能超过 500 字")
    private String secretKnowledge;
}
