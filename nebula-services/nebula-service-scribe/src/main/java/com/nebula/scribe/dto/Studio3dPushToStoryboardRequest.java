package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 3D 渲染产物一键回写分镜镜头请求对象
 * 1. 指定目标作品、分镜集、分镜镜头以及要投递的产物槽位类型列表
 * 2. 支持控制是否将本次投递版本设为对应槽位当前采用版本
 *
 * @date: 2026-12-31 18:18:00
 * @author xiangqian
 */
@Data
public class Studio3dPushToStoryboardRequest {

    /**
     * 目标作品 ID
     */
    @NotNull(message = "目标作品 ID 不能为空")
    private Long workId;

    /**
     * 目标分镜集 ID
     */
    @NotNull(message = "目标分镜集 ID 不能为空")
    private Long episodeId;

    /**
     * 目标分镜镜头 ID
     */
    @NotNull(message = "目标分镜镜头 ID 不能为空")
    private Long shotId;

    /**
     * 要投递的产物类型子集（final_video / previs_video / depth_video / depth_frame0）；为空表示投递全部已上传产物
     */
    private List<String> outputKinds;

    /**
     * 是否将投递产物设为对应槽位当前采用版本（默认 true）
     */
    private Boolean select;

    /**
     * 可选附加备注
     */
    @Size(max = 400, message = "备注最多 400 个字符")
    private String note;
}
