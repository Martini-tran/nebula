package com.nebula.scribe.service;

import com.nebula.scribe.dto.ImageGenerateRequest;
import com.nebula.scribe.vo.ImageGenerateResultVO;

import java.util.Map;

/**
 * 写作台 AI 生图业务服务接口
 * 1. 提供站内生图服务就绪状态查询能力
 * 2. 提供文生图与参考图引导图生图统一生成入口，服务视觉定妆与短剧分镜首帧制作
 *
 * @date: 2026-12-26 19:02:00
 * @author xiangqian
 */
public interface ScribeImageService {

    /**
     * 查询站内 AI 生图服务就绪状态与能力元数据
     *
     * @return 状态信息映射
     */
    Map<String, Object> status();

    /**
     * 执行一次 AI 生图（自动按画幅换算尺寸并处理负向词与参考图）
     *
     * @param req 生图请求参数
     * @return 生图结果视图
     */
    ImageGenerateResultVO generate(ImageGenerateRequest req);
}
