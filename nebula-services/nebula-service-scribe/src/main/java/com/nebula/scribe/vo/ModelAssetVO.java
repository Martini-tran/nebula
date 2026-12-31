package com.nebula.scribe.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 3D 模型资产完整视图（含文件列表与作品引用记录）
 */
@Data
public class ModelAssetVO {

    private String id;

    private String name;

    private String category;

    private Map<String, String> facets;

    private List<String> tags;

    private String description;

    private String source;

    private String coverUrl;

    private String previewGlbUrl;

    private List<FileItem> files;

    private List<UsageItem> usages;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    @Data
    public static class FileItem {
        private String id;
        private String format;
        private String fileName;
        private String fileUrl;
        private Long fileSize;
        private Boolean isPreview;
        private String remark;
        private LocalDateTime createdAt;
    }

    @Data
    public static class UsageItem {
        private String id;
        private String workId;
        private String workTitle;
        private String usageType;
        private String targetName;
        private String snapshotUrl;
        private String remark;
        private LocalDateTime createdAt;
    }
}
