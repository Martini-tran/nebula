package com.nebula.scribe.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 3D 场景工程响应视图对象
 * 1. 聚合 3D 场景工程元信息、已归档工程文件直链、绑定模型资产清单与有序镜头列表
 * 2. 主键及关联 ID 以字符串输出，防止前端大整型精度丢失
 *
 * @date: 2026-12-31 18:18:00
 * @author xiangqian
 */
@Data
public class Studio3dProjectVO {

    /**
     * 3D 场景工程主键 ID
     */
    private String id;

    /**
     * 工程名称
     */
    private String name;

    /**
     * 可选关联作品 ID
     */
    private String workId;

    /**
     * 关联作品标题
     */
    private String workTitle;

    /**
     * 集数或场次备注
     */
    private String episodeLabel;

    /**
     * 出片路线：blender_direct / depth_ai_restyle
     */
    private String pipelineMode;

    /**
     * 渲染引擎：eevee_next / cycles / workbench_depth
     */
    private String renderEngine;

    /**
     * 画幅比例：9:16 / 16:9 / 1:1
     */
    private String aspectRatio;

    /**
     * 目标帧率
     */
    private Integer fps;

    /**
     * Blender 版本说明
     */
    private String blenderVersion;

    /**
     * 工程文件名
     */
    private String blendFileName;

    /**
     * 对象存储工程文件直链
     */
    private String blendFileUrl;

    /**
     * 工程文件大小（字节）
     */
    private Long blendFileSize;

    /**
     * 工程状态：blocking / ready / rendering / done
     */
    private String status;

    /**
     * 工程说明与布景备注
     */
    private String description;

    /**
     * 绑定的 3D 模型资产清单
     */
    private List<BoundAssetItem> boundAssets = new ArrayList<>();

    /**
     * 工程内编排的 3D 镜头列表
     */
    private List<ShotItem> shots = new ArrayList<>();

    /**
     * 创建时间
     */
    private LocalDateTime createdAt;

    /**
     * 更新时间
     */
    private LocalDateTime updatedAt;

    /**
     * 工程绑定的模型资产项视图
     * 1. 描述 3D 场景中引用的模型库条目元信息
     *
     * @date: 2026-12-31 18:18:00
     * @author xiangqian
     */
    @Data
    public static class BoundAssetItem {

        /**
         * 模型资产 ID
         */
        private String assetId;

        /**
         * 模型资产名称
         */
        private String assetName;

        /**
         * 模型分类编码
         */
        private String category;

        /**
         * 场景内职责备注
         */
        private String roleNote;
    }

    /**
     * 工程内 3D 镜头视图项
     * 1. 描述单镜帧区间、运镜说明与可选关联分镜位置
     *
     * @date: 2026-12-31 18:18:00
     * @author xiangqian
     */
    @Data
    public static class ShotItem {

        /**
         * 3D 镜头主键 ID
         */
        private String id;

        /**
         * 镜号（如 S01）
         */
        private String shotNo;

        /**
         * 镜头名称
         */
        private String title;

        /**
         * 起始帧号
         */
        private Integer startFrame;

        /**
         * 结束帧号
         */
        private Integer endFrame;

        /**
         * 机位与运镜说明
         */
        private String cameraMove;

        /**
         * 动作或路径约束备注
         */
        private String motionNote;

        /**
         * 可选直连作品分镜集 ID
         */
        private String linkedEpisodeId;

        /**
         * 可选直连作品分镜镜头 ID
         */
        private String linkedShotId;

        /**
         * 镜头状态：draft / exported / rendered
         */
        private String status;
    }
}
