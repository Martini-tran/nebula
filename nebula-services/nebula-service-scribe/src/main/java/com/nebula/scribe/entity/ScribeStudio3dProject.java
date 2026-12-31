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
 * 3D 场景工程主表实体（对应 {@code scribe_studio3d_project}）
 * 1. 管理 Blender 3D 场景工程元信息、双路线配置（3D 直出 / Depth 预演+AI 重绘）与关联作品
 * 2. 支持归档 {@code .blend/.zip} 工程文件直链与绑定 3D 模型库资产列表
 *
 * @date: 2026-12-31 18:15:00
 * @author xiangqian
 */
@Data
@TableName("scribe_studio3d_project")
public class ScribeStudio3dProject implements Serializable {

    /**
     * 序列化版本号
     */
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 3D 场景工程主键 ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属作者用户 ID
     */
    private Long userId;

    /**
     * 可选关联作品 ID
     */
    private Long workId;

    /**
     * 关联作品标题快照
     */
    private String workTitle;

    /**
     * 集数或场次备注
     */
    private String episodeLabel;

    /**
     * 3D 场景工程名称
     */
    private String name;

    /**
     * 3D 出片路线：blender_direct（3D 直出）、depth_ai_restyle（Depth 预演+AI 重绘）
     */
    private String pipelineMode;

    /**
     * 渲染引擎：eevee_next、cycles、workbench_depth
     */
    private String renderEngine;

    /**
     * 画幅比例：9:16、16:9、1:1
     */
    private String aspectRatio;

    /**
     * 目标帧率（FPS）
     */
    private Integer fps;

    /**
     * Blender 版本说明（如 Blender 4.2 LTS）
     */
    private String blenderVersion;

    /**
     * 工程文件名（如 ep01_chase.blend）
     */
    private String blendFileName;

    /**
     * 对象存储工程文件直链
     */
    private String blendFileUrl;

    /**
     * 工程文件大小（单位：字节）
     */
    private Long blendFileSize;

    /**
     * 工程状态：blocking（搭建中）、ready（待渲染）、rendering（渲染中）、done（已出片）
     */
    private String status;

    /**
     * 工程说明与布景备注
     */
    private String description;

    /**
     * 绑定 3D 模型库资产 JSON 数组
     */
    private String boundAssets;

    /**
     * 创建人用户 ID
     */
    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /**
     * 更新人用户 ID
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
    @TableLogic(value = "0", delval = "1")
    private Integer deleted;

    /**
     * 删除时间
     */
    private LocalDateTime deleteTime;
}
