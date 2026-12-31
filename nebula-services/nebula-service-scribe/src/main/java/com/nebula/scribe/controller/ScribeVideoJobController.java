package com.nebula.scribe.controller;

import cn.dev33.satoken.apikey.annotation.SaCheckApiKey;
import com.nebula.common.core.domain.R;
import com.nebula.scribe.dto.ShotEndFrameGenerateRequest;
import com.nebula.scribe.dto.VideoJobPollRequest;
import com.nebula.scribe.dto.VideoJobSubmitRequest;
import com.nebula.scribe.service.ScribeVideoJobService;
import com.nebula.scribe.vo.VideoJobVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 统一视频生成、一致尾帧 I2I 与 3D Depth AI 重绘控制器
 * 1. 提供 M2 单步一致尾帧图生图入口（基于选定首帧 + 角色定妆正脸生成并入库 {@code end_frame} 槽位）
 * 2. 提供 M4 异步视频与 3D Depth 重绘任务提交、主动轮询、ComfyUI Workflow 导出与成片回传接口
 *
 * @date: 2026-12-31 20:10:00
 * @author xiangqian
 */
@RestController
@RequestMapping("/video")
@SaCheckApiKey
@RequiredArgsConstructor
public class ScribeVideoJobController {

    /**
     * 统一视频生成与尾帧编排服务
     */
    private final ScribeVideoJobService videoJobService;

    /**
     * 查询服务端已注册的视频生成提供商与标准化 ComfyUI Workflow 模板清单
     *
     * @return 提供商与模板能力元数据
     */
    @GetMapping("/capabilities")
    public R<Map<String, Object>> capabilities() {
        return R.success(videoJobService.capabilities());
    }

    /**
     * 基于分镜当前选定首帧 + 绑定角色定妆正脸，执行单步 I2I 生成一致尾帧并自动入库 {@code end_frame} 槽位
     *
     * @param workId    作品 ID
     * @param episodeId 分镜集 ID
     * @param shotId    分镜镜头 ID
     * @param req       单步变化描述与参考图开关
     * @return 生成结果与更新后的镜头视图
     */
    @PostMapping("/works/{workId}/episodes/{episodeId}/shots/{shotId}/end-frame")
    public R<Map<String, Object>> generateShotEndFrame(
            @PathVariable Long workId,
            @PathVariable Long episodeId,
            @PathVariable Long shotId,
            @RequestBody @Valid ShotEndFrameGenerateRequest req) {
        return R.success(videoJobService.generateShotEndFrame(workId, episodeId, shotId, req));
    }

    /**
     * 查询当前作者名下的异步视频与 3D Depth 重绘任务列表
     *
     * @param workId    可选作品 ID 筛选
     * @param episodeId 可选分镜集 ID 筛选
     * @param shotId    可选分镜镜头 ID 筛选
     * @param status    可选任务状态筛选
     * @return 任务视图列表
     */
    @GetMapping("/jobs")
    public R<List<VideoJobVO>> listJobs(
            @RequestParam(required = false) Long workId,
            @RequestParam(required = false) Long episodeId,
            @RequestParam(required = false) Long shotId,
            @RequestParam(required = false) String status) {
        return R.success(videoJobService.listJobs(workId, episodeId, shotId, status));
    }

    /**
     * 查询单条视频生成任务详情（含参数注入后的 ComfyUI Workflow JSON）
     *
     * @param id 任务主键 ID
     * @return 任务详情视图
     */
    @GetMapping("/jobs/{id}")
    public R<VideoJobVO> getJob(@PathVariable Long id) {
        return R.success(videoJobService.getJob(id));
    }

    /**
     * 提交一条异步视频生成或 3D Depth AI 重绘任务
     *
     * @param req 提交请求体
     * @return 新建后的任务视图
     */
    @PostMapping("/jobs")
    public R<VideoJobVO> submitJob(@RequestBody @Valid VideoJobSubmitRequest req) {
        return R.success(videoJobService.submitJob(req));
    }

    /**
     * 主动轮询外部视频提供商进度；上游完成后自动永久转存至 MinIO 并回写目标分镜抽卡池
     *
     * @param id  任务主键 ID
     * @param req 可选临时覆写的 ComfyUI 地址与密钥（通过请求体传递）
     * @return 最新任务视图
     */
    @PostMapping("/jobs/{id}/poll")
    public R<VideoJobVO> pollJob(
            @PathVariable Long id,
            @RequestBody(required = false) VideoJobPollRequest req) {
        String baseUrl = req != null ? req.getProviderBaseUrl() : null;
        String apiKey = req != null ? req.getProviderApiKey() : null;
        return R.success(videoJobService.pollJob(id, baseUrl, apiKey));
    }

    /**
     * 手动或脚本上传外部跑完的成片视频或首帧图片，自动归档 MinIO 并回写目标分镜抽卡池
     *
     * @param id   任务主键 ID
     * @param file 成片 MP4/WebM/MOV 或首帧图片文件
     * @param note 可选备注
     * @return 完成后的任务视图
     */
    @PostMapping(value = "/jobs/{id}/upload-result", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<VideoJobVO> completeJobWithUpload(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "note", required = false) String note) {
        return R.success(videoJobService.completeJobWithUpload(id, file, note));
    }

    /**
     * 删除一条异步视频生成任务记录
     *
     * @param id 任务主键 ID
     * @return 空成功响应
     */
    @DeleteMapping("/jobs/{id}")
    public R<Void> deleteJob(@PathVariable Long id) {
        videoJobService.deleteJob(id);
        return R.success();
    }
}
