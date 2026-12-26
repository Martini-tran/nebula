package com.nebula.scribe.dto;

import lombok.Data;

/**
 * 分镜镜头抽卡版本池条目
 * 1. 记录单镜生成的首帧或视频候选版本素材地址、模型与种子参数
 * 2. 通过 {@code selected} 标记当前选定入片的最终版本
 *
 * @date: 2026-12-26 17:35:00
 * @author xiangqian
 */
@Data
public class ShotTakeDTO {

    /**
     * 版本唯一标识（前端生成或后端兜底生成）
     */
    private String id;

    /**
     * 版本名称标签，如：Take 01 · 电影冷调
     */
    private String label;

    /**
     * 素材类型取值：keyframe首帧图、video视频片段
     */
    private String kind;

    /**
     * 封面或首帧图片URL
     */
    private String imageUrl;

    /**
     * 生成视频地址（仅视频版本或可预览版本填写）
     */
    private String videoUrl;

    /**
     * 使用的生成模型名称，如：Kling 1.6 / Seedance
     */
    private String model;

    /**
     * 复现用随机种子
     */
    private String seed;

    /**
     * 导演评审或抽卡备注
     */
    private String note;

    /**
     * 是否选定入片：true已选定、false备选
     */
    private Boolean selected;

    /**
     * 创建时间字符串（ISO-8601 或 yyyy-MM-dd HH:mm:ss）
     */
    private String createTime;
}
