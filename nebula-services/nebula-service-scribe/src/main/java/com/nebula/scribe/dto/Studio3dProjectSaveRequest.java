package com.nebula.scribe.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 3D 场景工程创建与更新请求对象
 * 1. 承载双路线（Blender 3D 直出 / Depth 预演+AI 重绘）的工程配置与模型库绑定清单
 * 2. 支持关联作品 ID 与集数备注，便于后续出片直接回写分镜
 *
 * @date: 2026-12-31 18:18:00
 * @author xiangqian
 */
@Data
public class Studio3dProjectSaveRequest {

    /**
     * 3D 场景工程名称
     */
    @NotBlank(message = "3D 场景工程名称不能为空")
    @Size(max = 160, message = "工程名称最多 160 个字符")
    private String name;

    /**
     * 可选关联作品 ID
     */
    private Long workId;

    /**
     * 可选关联作品标题（后端会在传入 workId 时优先以真实作品标题校准）
     */
    @Size(max = 160, message = "作品标题最多 160 个字符")
    private String workTitle;

    /**
     * 集数或场次备注
     */
    @Size(max = 160, message = "集数备注最多 160 个字符")
    private String episodeLabel;

    /**
     * 3D 出片路线：blender_direct / depth_ai_restyle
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
     * 目标帧率（8~60）
     */
    @Min(value = 8, message = "帧率不能低于 8fps")
    @Max(value = 60, message = "帧率不能超过 60fps")
    private Integer fps;

    /**
     * Blender 版本说明
     */
    @Size(max = 64, message = "Blender 版本说明最多 64 个字符")
    private String blenderVersion;

    /**
     * 工程文件名（如 ep01_chase.blend）
     */
    @Size(max = 260, message = "工程文件名最多 260 个字符")
    private String blendFileName;

    /**
     * 工程状态：blocking / ready / rendering / done
     */
    private String status;

    /**
     * 工程说明与布景备注
     */
    private String description;

    /**
     * 绑定的 3D 模型库资产列表
     */
    private List<BoundAssetItem> boundAssets;

    /**
     * 绑定的 3D 模型库资产项
     * 1. 描述 3D 场景工程所引用的模型库资产标识、名称、分类与场景角色说明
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
}
