package com.nebula.scribe.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 3D 渲染与出片任务响应视图对象
 * 1. 返回渲染任务规格、进度、产物 MinIO 直链清单及关联工程/镜头帧区间，便于前端直接生成 CLI 命令、在线预览与回写分镜
 *
 * @date: 2026-12-31 18:18:00
 * @author xiangqian
 */
@Data
public class Studio3dRenderJobVO {

    /**
     * 渲染任务主键 ID
     */
    private String id;

    /**
     * 所属 3D 场景工程 ID
     */
    private String projectId;

    /**
     * 所属工程名称
     */
    private String projectName;

    /**
     * 工程文件名（供生成 CLI 命令）
     */
    private String blendFileName;

    /**
     * 工程文件下载直链
     */
    private String blendFileUrl;

    /**
     * 画幅比例（9:16 / 16:9 / 1:1）
     */
    private String aspectRatio;

    /**
     * 目标 3D 镜头 ID（为空表示整工程）
     */
    private String shotId;

    /**
     * 镜头镜号（如 S01）
     */
    private String shotNo;

    /**
     * 镜头标签
     */
    private String shotLabel;

    /**
     * 镜头起始帧（空表示使用 .blend 默认帧范围）
     */
    private Integer startFrame;

    /**
     * 镜头结束帧（空表示使用 .blend 默认帧范围）
     */
    private Integer endFrame;

    /**
     * 目标镜头预绑定的分镜集 ID（便捷回写）
     */
    private String linkedEpisodeId;

    /**
     * 目标镜头预绑定的分镜镜头 ID（便捷回写）
     */
    private String linkedShotId;

    /**
     * 关联作品 ID
     */
    private String workId;

    /**
     * 关联作品标题
     */
    private String workTitle;

    /**
     * 出片路线：blender_direct / depth_ai_restyle
     */
    private String pipelineMode;

    /**
     * 渲染引擎：eevee_next / cycles / workbench_depth
     */
    private String renderEngine;

    /**
     * 输出分辨率
     */
    private String resolution;

    /**
     * 输出帧率
     */
    private Integer fps;

    /**
     * 采样数
     */
    private Integer samples;

    /**
     * 任务状态：queued / running / succeeded / failed
     */
    private String status;

    /**
     * 渲染进度百分比（0~100）
     */
    private Integer progress;

    /**
     * 产物清单（含已归档至 MinIO 的预览与下载直链）
     */
    private List<OutputItem> outputs = new ArrayList<>();

    /**
     * 失败错误信息
     */
    private String errorMessage;

    /**
     * 最近一次回写到的分镜集 ID
     */
    private String pushedEpisodeId;

    /**
     * 最近一次回写到的分镜镜头 ID
     */
    private String pushedShotId;

    /**
     * 最近一次回写分镜时间
     */
    private LocalDateTime pushedAt;

    /**
     * 创建时间
     */
    private LocalDateTime createdAt;

    /**
     * 更新时间
     */
    private LocalDateTime updatedAt;

    /**
     * 渲染产物条目视图
     * 1. 描述单个输出文件槽位的类型、文件名、永久直链与体积信息
     *
     * @date: 2026-12-31 18:18:00
     * @author xiangqian
     */
    @Data
    public static class OutputItem {

        /**
         * 展示名称（如 3D 直出成片 / Depth 深度视频）
         */
        private String label;

        /**
         * 产物类型：final_video / previs_video / depth_video / depth_frame0
         */
        private String kind;

        /**
         * 文件名
         */
        private String fileName;

        /**
         * 对象存储永久访问直链（未上传时为空）
         */
        private String url;

        /**
         * 文件大小（字节）
         */
        private Long fileSize;

        /**
         * 上传完成时间字符串（ISO-8601）
         */
        private String uploadedAt;
    }
}
