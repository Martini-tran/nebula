package com.nebula.scribe.service;

import com.nebula.scribe.dto.ShotEndFrameGenerateRequest;
import com.nebula.scribe.dto.VideoJobSubmitRequest;
import com.nebula.scribe.vo.VideoJobVO;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 统一视频生成与首尾帧/3D Depth AI 重绘编排服务接口
 * 1. 提供基于首帧单步图生图（I2I）生成一致尾帧的闭环能力（M2）
 * 2. 提供跨提供商的异步视频任务提交、角色定妆正脸自动透传、外部轮询归档 MinIO 与手工回传完成能力（M4）
 *
 * @date: 2026-12-31 20:02:00
 * @author xiangqian
 */
public interface ScribeVideoJobService {

    /**
     * 查询已注册的视频生成提供商与标准化 ComfyUI 工作流模板清单
     *
     * @return 包含 providers 与 workflows 的能力元数据映射
     */
    Map<String, Object> capabilities();

    /**
     * 基于当前分镜镜头选定首帧 + 绑定角色定妆正脸执行单步 I2I 编辑，生成一致尾帧并写入 {@code end_frame} 槽位
     *
     * @param workId    作品 ID
     * @param episodeId 分镜集 ID
     * @param shotId    分镜镜头 ID
     * @param req       单步变化描述与参数请求体
     * @return 包含更新后镜头（shot）、尾帧地址（imageUrl）、Take ID 与耗时的结果映射
     */
    Map<String, Object> generateShotEndFrame(Long workId,
                                             Long episodeId,
                                             Long shotId,
                                             ShotEndFrameGenerateRequest req);

    /**
     * 提交一条异步视频生成或 3D Depth AI 重绘任务（自动聚合分镜槽位与角色定妆正脸）
     *
     * @param req 提交请求体
     * @return 新建后的视频任务视图（含已编译 ComfyUI Workflow JSON）
     */
    VideoJobVO submitJob(VideoJobSubmitRequest req);

    /**
     * 查询当前作者名下的视频生成任务列表
     *
     * @param workId    可选作品 ID 筛选
     * @param episodeId 可选分镜集 ID 筛选
     * @param shotId    可选分镜镜头 ID 筛选
     * @param status    可选状态筛选
     * @return 按创建时间倒序排列的任务列表
     */
    List<VideoJobVO> listJobs(Long workId, Long episodeId, Long shotId, String status);

    /**
     * 查询单个视频生成任务详情（含完整编译后 Workflow JSON）
     *
     * @param jobId 任务主键 ID
     * @return 任务详情视图
     */
    VideoJobVO getJob(Long jobId);

    /**
     * 主动轮询外部视频提供商任务状态；若上游已完成则自动转存至 MinIO 并回写分镜抽卡池
     *
     * @param jobId           任务主键 ID
     * @param overrideBaseUrl 可选覆写服务地址
     * @param overrideApiKey  可选覆写密钥
     * @return 最新任务视图
     */
    VideoJobVO pollJob(Long jobId, String overrideBaseUrl, String overrideApiKey);

    /**
     * 手动或脚本上传已完成渲染的视频/首帧文件，自动归档 MinIO、回写分镜并标记任务成功
     *
     * @param jobId 任务主键 ID
     * @param file  成片 MP4/WebM/MOV 或首帧 PNG/JPEG/WebP
     * @param note  可选备注
     * @return 更新后的任务视图
     */
    VideoJobVO completeJobWithUpload(Long jobId, MultipartFile file, String note);

    /**
     * 逻辑删除一条视频生成任务记录
     *
     * @param jobId 任务主键 ID
     */
    void deleteJob(Long jobId);
}
