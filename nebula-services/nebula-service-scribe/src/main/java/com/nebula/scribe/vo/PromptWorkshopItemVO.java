package com.nebula.scribe.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 提示词工坊模板全量视图对象
 * 1. 聚合 {@code ai_prompt} 模板内容、{@code scribe_prompt_meta} 多维分类标签、采纳率健康度指标与待发布草稿提示
 * 2. 在详情接口中同时返回不可变版本历史列表与最近反馈样本列表
 *
 * @date: 2026-12-27 23:28:00
 * @author xiangqian
 */
@Data
public class PromptWorkshopItemVO {

    /**
     * 共享表 ai_prompt 主键ID（仅内置未落库时为空）
     */
    private String id;

    /**
     * 提示词唯一编码（如 {@code scribe.image.casting.character}）
     */
    private String promptCode;

    /**
     * 提示词中文名称
     */
    private String name;

    /**
     * 消息角色：system / user / assistant
     */
    private String role;

    /**
     * 当前生效提示词正文
     */
    private String content;

    /**
     * 默认负向排除词（生图/生视频场景）
     */
    private String negativePrompt;

    /**
     * 变量声明列表
     */
    private List<Map<String, Object>> variables;

    /**
     * 备注与适用场景说明
     */
    private String remark;

    /**
     * 来源：database / builtin
     */
    private String source;

    /**
     * 创作阶段：writing / casting / storyboard / video / review / cover / memory / general
     */
    private String stage;

    /**
     * 适配题材画风：general / cinematic_ancient / modern_urban / cyber_noir / anime / realistic
     */
    private String style;

    /**
     * 适配模型家族：general / llm / gemini_image / flux / kling / seedance
     */
    private String modelFamily;

    /**
     * 作用域：platform / author / work
     */
    private String scope;

    /**
     * 归属作品ID（scope=work 时有值）
     */
    private String workId;

    /**
     * 分类标签列表
     */
    private List<String> tags;

    /**
     * 模板状态：draft / active / archived
     */
    private String status;

    /**
     * 当前生效版本号
     */
    private Integer activeVersion;

    /**
     * 最新待审核草稿版本号（无草稿时为空）
     */
    private Integer latestDraftVersion;

    /**
     * 历史版本总数
     */
    private Integer versionCount;

    /**
     * 累计采纳次数
     */
    private Integer adoptedCount;

    /**
     * 累计淘汰次数
     */
    private Integer rejectedCount;

    /**
     * 累计触发精修改图次数
     */
    private Integer refineCount;

    /**
     * 采纳率百分比（0~100，无样本时为空）
     */
    private Integer adoptionRate;

    /**
     * 健康度判定：healthy（良好）/ attention（建议优化）/ unrated（暂无足够样本）
     */
    private String healthStatus;

    /**
     * 最近更新时间
     */
    private LocalDateTime updateTime;

    /**
     * 版本历史列表（详情接口返回）
     */
    private List<PromptVersionVO> versions;

    /**
     * 最近反馈样本列表（详情接口返回）
     */
    private List<PromptFeedbackVO> feedbacks;

    /**
     * 缺陷标签聚合计数（详情接口返回）
     */
    private Map<String, Integer> issueTagCounts;
}
