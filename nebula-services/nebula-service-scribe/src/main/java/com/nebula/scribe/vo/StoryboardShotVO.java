package com.nebula.scribe.vo;

import com.nebula.scribe.dto.ShotCharacterBindingDTO;
import com.nebula.scribe.dto.ShotTakeDTO;
import com.nebula.scribe.dto.ShotVideoConfigDTO;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 短剧分镜镜头响应视图
 * 1. 与前端 {@code StoryboardShot} 类型字段一一对应，主键以字符串形式返回
 * 2. 包含原文段落锚点、时间线节拍坐标、视觉资产绑定、视听脚本与多版本抽卡池
 *
 * @date: 2026-12-26 17:35:00
 * @author xiangqian
 */
@Data
public class StoryboardShotVO {

    /**
     * 镜头ID（字符串序列化形式）
     */
    private String id;

    /**
     * 集内排序值
     */
    private Integer sortOrder;

    /**
     * 单镜时长（单位：秒）
     */
    private Integer durationSec;

    /**
     * 景别编码
     */
    private String shotSize;

    /**
     * 运镜方式编码
     */
    private String cameraMove;

    /**
     * 机位角度编码
     */
    private String cameraAngle;

    /**
     * 剪辑续接方式编码
     */
    private String continuity;

    /**
     * 转场或轴线提醒
     */
    private String transitionNote;

    /**
     * 原文锚点章节ID
     */
    private Long sourceChapterId;

    /**
     * 对应章节正文段落编号列表（1-indexed）
     */
    private List<Integer> sourceParagraphs;

    /**
     * 原文摘录快照
     */
    private String sourceQuote;

    /**
     * 关联时间线事件ID
     */
    private Long timelineEventId;

    /**
     * 剧情节拍编码
     */
    private String beatType;

    /**
     * 情绪/冲突张力值（1~5）
     */
    private Integer tension;

    /**
     * 绑定角色及其定妆造型组列表
     */
    private List<ShotCharacterBindingDTO> characterBindings;

    /**
     * 绑定场景设定条目ID
     */
    private Long locationId;

    /**
     * 绑定场景定妆图集组ID
     */
    private String locationGroupId;

    /**
     * 绑定关键道具设定条目ID列表
     */
    private List<Long> itemIds;

    /**
     * 画面动作与构图描述
     */
    private String visualAction;

    /**
     * 角色台词或独白
     */
    private String dialogue;

    /**
     * 说话角色设定条目ID
     */
    private Long speakerId;

    /**
     * 声音与口型驱动模式编码
     */
    private String voiceMode;

    /**
     * 音效与BGM提示
     */
    private String sfx;

    /**
     * 单镜首帧生图提示词（融合定妆外貌、场景材质与画风圣经）
     */
    private String imagePrompt;

    /**
     * 单镜生视频提示词（I2V 动静分离）
     */
    private String videoPrompt;

    /**
     * 单镜生视频结构化控速与防漂移配置
     */
    private ShotVideoConfigDTO videoConfig;

    /**
     * 单镜出片状态编码
     */
    private String status;

    /**
     * 多版本抽卡池
     */
    private List<ShotTakeDTO> takes;

    /**
     * 最近更新时间
     */
    private LocalDateTime updateTime;
}
