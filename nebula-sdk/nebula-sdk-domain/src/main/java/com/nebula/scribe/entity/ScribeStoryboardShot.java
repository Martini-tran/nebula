package com.nebula.scribe.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 写作台短剧分镜镜头表实体（对应表 {@code scribe_storyboard_shot}）
 * 1. 打通小说原文段落、时间线剧情节点、定妆多图资产与单镜视听脚本
 * 2. 存储镜头排序、镜长、景别运镜、生视频提示词、出片状态及多版本抽卡池 JSON
 *
 * @date: 2026-12-26 17:30:00
 * @author xiangqian
 */
@Data
@TableName("scribe_storyboard_shot")
public class ScribeStoryboardShot implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 镜头主键ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属作品ID
     */
    private Long workId;

    /**
     * 所属分镜集ID（关联 scribe_storyboard_episode.id）
     */
    private Long episodeId;

    /**
     * 集内排序值，按 1000 间隔稀疏分配
     */
    private Integer sortOrder;

    /**
     * 单镜时长（单位：秒），建议 2~10 秒
     */
    private Integer durationSec;

    /**
     * 景别取值：extreme_closeup/closeup/medium_close/medium/full/wide
     */
    private String shotSize;

    /**
     * 运镜方式取值：static/push_in/pull_out/pan/follow/orbit/handheld
     */
    private String cameraMove;

    /**
     * 机位角度取值：eye/low/high/ots/dutch
     */
    private String cameraAngle;

    /**
     * 镜间剪辑续接方式取值：cut/carry_tail/shot_reverse/j_cut/l_cut
     */
    private String continuity;

    /**
     * 转场或轴线提醒备注
     */
    private String transitionNote;

    /**
     * 原文锚点来源章节ID
     */
    private Long sourceChapterId;

    /**
     * 对应章节正文段落编号列表（1-indexed），JSON 整型数组结构
     */
    private String sourceParagraphs;

    /**
     * 原文摘录快照
     */
    private String sourceQuote;

    /**
     * 关联时间线剧情事件ID
     */
    private Long timelineEventId;

    /**
     * 剧情节拍取值：hook/setup/conflict/twist/climax/cliffhanger
     */
    private String beatType;

    /**
     * 情绪与冲突张力值，取值范围 1~5
     */
    private Integer tension;

    /**
     * 镜头绑定角色与造型组列表，JSON 数组结构（元素含 characterId、groupId）
     */
    private String characterBindings;

    /**
     * 绑定场景设定条目ID
     */
    private Long locationId;

    /**
     * 绑定场景定妆图集组ID
     */
    private String locationGroupId;

    /**
     * 绑定关键道具设定条目ID列表，JSON Long 数组结构
     */
    private String itemIds;

    /**
     * 画面动作与构图描述
     */
    private String visualAction;

    /**
     * 角色台词或独白文案
     */
    private String dialogue;

    /**
     * 说话角色设定条目ID
     */
    private Long speakerId;

    /**
     * 声音与口型驱动模式取值：lipsync/vo/os/silent
     */
    private String voiceMode;

    /**
     * 音效与背景音乐提示
     */
    private String sfx;

    /**
     * 单镜首帧生图提示词（融合定妆外貌、场景材质与全剧画风圣经）
     */
    private String imagePrompt;

    /**
     * 单镜生视频提示词（I2V 动静分离，仅描述动作、微物理、运镜与防变形护栏）
     */
    private String videoPrompt;

    /**
     * 单镜生视频结构化控速与防漂移配置（JSON 对象）
     */
    private String videoConfig;

    /**
     * 单镜出片状态取值：draft/keyframe_ready/video_ready/approved
     */
    private String status;

    /**
     * 多版本抽卡池，JSON 数组结构（首帧/视频候选版本及选定入片标记）
     */
    private String takes;

    /**
     * 创建人ID
     */
    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /**
     * 更新人ID
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    /**
     * 更新时间
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /**
     * 逻辑删除标记：0未删除、1已删除
     */
    @TableLogic
    private Integer deleted;

    /**
     * 逻辑删除时间
     */
    private LocalDateTime deleteTime;
}
