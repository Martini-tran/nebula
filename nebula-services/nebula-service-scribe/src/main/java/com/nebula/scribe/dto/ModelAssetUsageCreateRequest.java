package com.nebula.scribe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 3D 模型作品引用记录创建请求
 */
@Data
public class ModelAssetUsageCreateRequest {

    @NotNull(message = "关联作品不能为空")
    private Long workId;

    @NotBlank(message = "关联作品名称不能为空")
    private String workTitle;

    private String usageType;

    private String targetName;

    private String snapshotUrl;

    private String remark;
}
