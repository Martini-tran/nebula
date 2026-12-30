package com.nebula.scribe.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 整集保存分镜镜头列表请求体
 * 1. 以有序全量镜头列表方式同步单集的增、改、删、重排与抽卡池变更
 * 2. 服务端按数组顺序重算稀疏排序值，并在同一事务内完成增量落库
 *
 * @date: 2026-12-26 17:35:00
 * @author xiangqian
 */
@Data
public class StoryboardShotsSaveRequest {

    /**
     * 本集有序镜头列表（允许空列表以清空本集分镜）
     */
    @NotNull(message = "镜头列表不能为空")
    @Valid
    private List<StoryboardShotItem> shots;

    /**
     * 单个镜头保存项
     * 1. 承载前端编辑态镜头的全部视听脚本、原文锚点、资产绑定与抽卡版本池字段
     * 2. 若 {@code id} 命中本集既有镜头主键则就地更新，否则新建镜头记录
     *
     * @date: 2026-12-26 17:35:00
     * @author xiangqian
     */
    @Data
    public static class StoryboardShotItem {

        /**
         * 镜头ID（已有镜头传后端返回的数字字符串，新建镜头可为空或前端临时ID）
         */
        private String id;

        /**
         * 客户端排序值（服务端按列表顺序以 1000 间隔统一重算）
         */
        private Integer sortOrder;

        /**
         * 单镜时长（单位：秒）
         */
        @Min(value = 1, message = "单镜时长不能小于 1 秒")
        @Max(value = 120, message = "单镜时长不能超过 120 秒")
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
         * 镜间剪辑续接方式编码
         */
        private String continuity;

        /**
         * 转场或轴线提醒
         */
        @Size(max = 300, message = "转场提醒不能超过 300 字")
        private String transitionNote;

        /**
         * 原文锚点来源章节ID
         */
        private Long sourceChapterId;

        /**
         * 对应章节正文段落编号列表（1-indexed）
         */
        private List<Integer> sourceParagraphs;

        /**
         * 原文摘录快照
         */
        @Size(max = 4000, message = "原文摘录过长")
        private String sourceQuote;

        /**
         * 关联时间线事件ID
         */
        private Long timelineEventId;

        /**
         * 短剧剧情节拍编码
         */
        private String beatType;

        /**
         * 情绪/冲突张力值（1~5）
         */
        @Min(value = 1, message = "张力值范围为 1~5")
        @Max(value = 5, message = "张力值范围为 1~5")
        private Integer tension;

        /**
         * 镜头绑定的角色及其定妆造型组列表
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
        @Size(max = 4000, message = "画面动作描述过长")
        private String visualAction;

        /**
         * 角色台词或独白文案
         */
        @Size(max = 2000, message = "台词内容过长")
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
        @Size(max = 300, message = "音效提示不能超过 300 字")
        private String sfx;

        /**
         * 单镜首帧生图提示词（融合定妆外貌、场景材质与画风圣经）
         */
        @Size(max = 6000, message = "生图提示词过长")
        private String imagePrompt;

        /**
         * 单镜生视频提示词（I2V 动静分离）
         */
        @Size(max = 6000, message = "生视频提示词过长")
        private String videoPrompt;

        /**
         * 单镜生视频结构化控速与防漂移配置
         */
        @Valid
        private ShotVideoConfigDTO videoConfig;

        /**
         * 单镜出片状态编码
         */
        private String status;

        /**
         * 抽卡版本池列表
         */
        private List<ShotTakeDTO> takes;
    }
}
