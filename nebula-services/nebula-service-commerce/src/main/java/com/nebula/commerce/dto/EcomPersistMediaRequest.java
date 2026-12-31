package com.nebula.commerce.dto;

import lombok.Data;

/**
 * 外部媒体 URL 转存对象存储请求参数
 * 1. 用于将第三方图生图、图生视频生成的临时直链永久归档至平台 MinIO
 *
 * @date: 2026-12-31 10:08:00
 * @author xiangqian
 */
@Data
public class EcomPersistMediaRequest {

    /**
     * 待转存的外部公网 HTTP(S) 媒体地址
     */
    private String url;

    /**
     * 可选归属带货项目ID
     */
    private Long projectId;

    /**
     * 业务分类（product / storyboard / video / talent / scene / cover）
     */
    private String category;

    /**
     * 可选期望媒体大类（image / video，留空自动识别）
     */
    private String expectedKind;
}
