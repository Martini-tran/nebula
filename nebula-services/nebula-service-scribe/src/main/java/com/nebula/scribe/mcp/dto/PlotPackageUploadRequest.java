package com.nebula.scribe.mcp.dto;

import com.nebula.scribe.dto.WorkCreateRequest;
import com.nebula.scribe.dto.WorkStyleBibleSaveRequest;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 本地 AI 一键上传完整剧情包请求对象
 * 1. 支持从零创建新作品或向既有 {@code workId} 增量导入整套剧情内容
 * 2. 关系网、时间线与角色音色支持直接用中文名称或章节标题互相引用，由服务端自动解析真实 ID
 *
 * @date: 2026-12-26 17:52:00
 * @author xiangqian
 */
@Data
public class PlotPackageUploadRequest {

    /**
     * 目标作品ID（不传且提供 {@code work} 时将自动创建新作品）
     */
    private Long workId;

    /**
     * 新建作品元数据（当 {@code workId} 为空时必填）
     */
    private WorkCreateRequest work;

    /**
     * 是否覆盖已有同名设定与同名章节：默认 false（增量复用已有设定并追加新章）
     */
    private Boolean overwriteExisting;

    /**
     * 按卷组织的章节列表（与平铺 {@code chapters} 二选一或同时传入）
     */
    private List<VolumeUploadItem> volumes;

    /**
     * 平铺章节列表（无分卷结构或直接追加到指定作品末尾）
     */
    private List<ChapterUploadItem> chapters;

    /**
     * 设定条目列表（人物、地点、势力、物品、规则）
     */
    private List<LoreUploadItem> lore;

    /**
     * 设定关系网边列表（通过 {@code sourceName}/{@code targetName} 关联设定条目）
     */
    private List<RelationUploadItem> relations;

    /**
     * 剧情时间线事件列表（通过 {@code chapterTitle}/{@code loreNames} 自动解析真实 ID）
     */
    private List<TimelineUploadItem> timeline;

    /**
     * 可选全剧画风圣经配置
     */
    private WorkStyleBibleSaveRequest styleBible;

    /**
     * 可选角色音色档案列表（通过 {@code characterName} 自动匹配角色设定）
     */
    private List<VoiceUploadItem> voices;

    /**
     * 分卷上传条目
     * 1. 定义卷名、卷梗概及卷内章节清单
     *
     * @date: 2026-12-26 17:52:00
     * @author xiangqian
     */
    @Data
    public static class VolumeUploadItem {

        /**
         * 卷标题
         */
        private String title;

        /**
         * 本卷梗概
         */
        private String synopsis;

        /**
         * 本卷包含的有序章节列表
         */
        private List<ChapterUploadItem> chapters;
    }

    /**
     * 章节上传条目
     * 1. 承载本地 AI 生成的章节标题、梗概、状态与纯文本正文
     *
     * @date: 2026-12-26 17:52:00
     * @author xiangqian
     */
    @Data
    public static class ChapterUploadItem {

        /**
         * 章节标题
         */
        private String title;

        /**
         * 本章梗概
         */
        private String synopsis;

        /**
         * 章节状态：outline/drafting/revising/done（缺省为 drafting）
         */
        private String status;

        /**
         * 章节正文（纯文本）
         */
        private String content;
    }

    /**
     * 设定条目上传项
     * 1. 用于一键导入人物、地点、物品、势力或世界观规则
     *
     * @date: 2026-12-26 17:52:00
     * @author xiangqian
     */
    @Data
    public static class LoreUploadItem {

        /**
         * 设定类型：character/location/faction/item/rule
         */
        private String kind;

        /**
         * 设定名称（作品内唯一，供关系网与时间线按名称引用）
         */
        private String name;

        /**
         * 别名列表
         */
        private List<String> aliases;

        /**
         * 一句话概述
         */
        private String summary;

        /**
         * 详细设定（Markdown）
         */
        private String detail;

        /**
         * 标签列表
         */
        private List<String> tags;

        /**
         * 是否固定为 AI 写作默认上下文
         */
        private Boolean pinned;
    }

    /**
     * 设定关系上传项
     * 1. 使用设定名称而非数据库 ID 描述人物/地点/物品之间的关联
     *
     * @date: 2026-12-26 17:52:00
     * @author xiangqian
     */
    @Data
    public static class RelationUploadItem {

        /**
         * 源设定名称（对应已有设定或本包内 {@code lore.name}）
         */
        private String sourceName;

        /**
         * 目标设定名称（对应已有设定或本包内 {@code lore.name}）
         */
        private String targetName;

        /**
         * 连线关系标签，如：师徒 / 死敌 / 佩带
         */
        private String label;

        /**
         * 关系语义类别：ally/rival/secret/belong/other
         */
        private String category;

        /**
         * 补充说明或伏笔备注
         */
        private String note;
    }

    /**
     * 时间线事件上传项
     * 1. 使用章节标题与设定名称自动关联章节和涉及人物/地点
     *
     * @date: 2026-12-26 17:52:00
     * @author xiangqian
     */
    @Data
    public static class TimelineUploadItem {

        /**
         * 故事内时间标签（如：第一夜 · 子时）
         */
        private String timeLabel;

        /**
         * 事件标题
         */
        private String title;

        /**
         * 事件经过、因果与伏笔备忘
         */
        private String summary;

        /**
         * 所属故事线：main/sub/hidden/flashback（缺省为 main）
         */
        private String track;

        /**
         * 关联章节标题（自动匹配已有章节或本包新建章节）
         */
        private String chapterTitle;

        /**
         * 涉及设定名称列表（人物、地点或道具名称，自动解析为 loreIds）
         */
        private List<String> loreNames;
    }

    /**
     * 角色音色档案上传项
     * 1. 按角色名称自动关联并配置声线、语速与 TTS 音色 ID
     *
     * @date: 2026-12-26 17:52:00
     * @author xiangqian
     */
    @Data
    public static class VoiceUploadItem {

        /**
         * 角色设定名称
         */
        private String characterName;

        /**
         * 声线人设定位
         */
        private String voiceTone;

        /**
         * 基准语速（字/秒，缺省 4.5）
         */
        private BigDecimal speakingRate;

        /**
         * 情绪演艺基调
         */
        private String emotionStyle;

        /**
         * 外部 TTS / 克隆音色 ID
         */
        private String ttsVoiceId;

        /**
         * 配音备注
         */
        private String sampleNote;
    }
}
