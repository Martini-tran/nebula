package com.nebula.commerce.dto;

import lombok.Data;

/**
 * 多模态审图缩略图压缩请求参数
 * 1. 将商品原图或分镜首帧等比压缩为低体积 JPEG Base64，供 AI 审图质检使用
 *
 * @date: 2026-12-31 10:08:00
 * @author xiangqian
 */
@Data
public class EcomThumbnailRequest {

    /**
     * 原始图片地址（支持 DataURI 或公网 HTTP(S) URL）
     */
    private String url;

    /**
     * 可选缩略图最长边像素（自动约束在 256 ~ 768，默认 512）
     */
    private Integer maxEdge;
}
