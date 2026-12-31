package com.nebula.scribe.controller;

import cn.dev33.satoken.apikey.annotation.SaCheckApiKey;
import com.nebula.common.core.domain.R;
import com.nebula.scribe.dto.Studio3dProjectSaveRequest;
import com.nebula.scribe.dto.Studio3dPushToStoryboardRequest;
import com.nebula.scribe.dto.Studio3dRenderCreateRequest;
import com.nebula.scribe.dto.Studio3dRenderStatusRequest;
import com.nebula.scribe.dto.Studio3dShotSaveRequest;
import com.nebula.scribe.service.ScribeStudio3dService;
import com.nebula.scribe.vo.Studio3dProjectVO;
import com.nebula.scribe.vo.Studio3dRenderJobVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 3D 制片工坊控制器
 * 1. 提供 3D 场景工程、工程文件归档、镜头帧区间编排及双路线渲染任务队列的完整 REST 接口
 * 2. 同时支持网页登录态与 {@code apikey} 请求头调用，便于 Blender CLI 无头脚本自动回传渲染进度与 MinIO 产物
 *
 * @date: 2026-12-31 18:22:00
 * @author xiangqian
 */
@RestController
@RequestMapping("/studio3d")
@SaCheckApiKey
@RequiredArgsConstructor
public class Studio3dController {

    /**
     * 3D 制片工坊核心服务
     */
    private final ScribeStudio3dService studio3dService;

    // -------------------------------------------------------------------------
    // 3D 场景工程与镜头编排
    // -------------------------------------------------------------------------

    /**
     * 查询当前作者的 3D 场景工程列表
     *
     * @param pipelineMode 可选出片路线筛选（blender_direct / depth_ai_restyle）
     * @param workId       可选关联作品 ID 筛选
     * @param keyword      可选关键词搜索
     * @return 3D 场景工程列表
     */
    @GetMapping("/projects")
    public R<List<Studio3dProjectVO>> listProjects(
            @RequestParam(required = false) String pipelineMode,
            @RequestParam(required = false) Long workId,
            @RequestParam(required = false) String keyword) {
        return R.success(studio3dService.listProjects(pipelineMode, workId, keyword));
    }

    /**
     * 查询单个 3D 场景工程详情
     *
     * @param id 3D 场景工程主键 ID
     * @return 3D 场景工程详情
     */
    @GetMapping("/projects/{id}")
    public R<Studio3dProjectVO> getProject(@PathVariable Long id) {
        return R.success(studio3dService.getProject(id));
    }

    /**
     * 新建 3D 场景工程
     *
     * @param req 创建请求体
     * @return 新建后的工程视图
     */
    @PostMapping("/projects")
    public R<Studio3dProjectVO> createProject(@RequestBody @Valid Studio3dProjectSaveRequest req) {
        return R.success(studio3dService.createProject(req));
    }

    /**
     * 更新 3D 场景工程
     *
     * @param id  3D 场景工程主键 ID
     * @param req 更新请求体
     * @return 更新后的工程视图
     */
    @PutMapping("/projects/{id}")
    public R<Studio3dProjectVO> updateProject(
            @PathVariable Long id,
            @RequestBody @Valid Studio3dProjectSaveRequest req) {
        return R.success(studio3dService.updateProject(id, req));
    }

    /**
     * 删除 3D 场景工程
     *
     * @param id 3D 场景工程主键 ID
     * @return 空成功响应
     */
    @DeleteMapping("/projects/{id}")
    public R<Void> deleteProject(@PathVariable Long id) {
        studio3dService.deleteProject(id);
        return R.success();
    }

    /**
     * 上传并归档 Blender {@code .blend} 或 {@code .zip} 工程文件到对象存储
     *
     * @param id   3D 场景工程主键 ID
     * @param file 工程文件
     * @return 更新后的工程视图
     */
    @PostMapping(value = "/projects/{id}/blend", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<Studio3dProjectVO> uploadBlendFile(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file) {
        return R.success(studio3dService.uploadBlendFile(id, file));
    }

    /**
     * 在 3D 场景工程下新增单条 3D 镜头
     *
     * @param id  3D 场景工程主键 ID
     * @param req 镜头保存请求体
     * @return 更新后的工程视图
     */
    @PostMapping("/projects/{id}/shots")
    public R<Studio3dProjectVO> addShot(
            @PathVariable Long id,
            @RequestBody @Valid Studio3dShotSaveRequest req) {
        return R.success(studio3dService.addShot(id, req));
    }

    /**
     * 更新 3D 场景工程下的单条 3D 镜头
     *
     * @param id     3D 场景工程主键 ID
     * @param shotId 3D 镜头主键 ID
     * @param req    镜头保存请求体
     * @return 更新后的工程视图
     */
    @PutMapping("/projects/{id}/shots/{shotId}")
    public R<Studio3dProjectVO> updateShot(
            @PathVariable Long id,
            @PathVariable Long shotId,
            @RequestBody @Valid Studio3dShotSaveRequest req) {
        return R.success(studio3dService.updateShot(id, shotId, req));
    }

    /**
     * 删除 3D 场景工程下的单条 3D 镜头
     *
     * @param id     3D 场景工程主键 ID
     * @param shotId 3D 镜头主键 ID
     * @return 更新后的工程视图
     */
    @DeleteMapping("/projects/{id}/shots/{shotId}")
    public R<Studio3dProjectVO> deleteShot(
            @PathVariable Long id,
            @PathVariable Long shotId) {
        return R.success(studio3dService.deleteShot(id, shotId));
    }

    // -------------------------------------------------------------------------
    // 3D 渲染与出片任务队列
    // -------------------------------------------------------------------------

    /**
     * 查询当前作者的 3D 渲染任务队列
     *
     * @param pipelineMode 可选出片路线筛选
     * @param status       可选状态筛选
     * @param projectId    可选工程 ID 筛选
     * @return 渲染任务列表
     */
    @GetMapping("/renders")
    public R<List<Studio3dRenderJobVO>> listRenderJobs(
            @RequestParam(required = false) String pipelineMode,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long projectId) {
        return R.success(studio3dService.listRenderJobs(pipelineMode, status, projectId));
    }

    /**
     * 创建新的 3D 渲染任务
     *
     * @param req 创建请求体
     * @return 新建后的渲染任务视图
     */
    @PostMapping("/renders")
    public R<Studio3dRenderJobVO> createRenderJob(@RequestBody @Valid Studio3dRenderCreateRequest req) {
        return R.success(studio3dService.createRenderJob(req));
    }

    /**
     * 更新 3D 渲染任务状态与实时进度（供网页、桌面端与 Blender CLI 脚本回调）
     *
     * @param id  渲染任务主键 ID
     * @param req 状态与进度更新请求体
     * @return 更新后的渲染任务视图
     */
    @PutMapping("/renders/{id}/status")
    public R<Studio3dRenderJobVO> updateRenderStatus(
            @PathVariable Long id,
            @RequestBody @Valid Studio3dRenderStatusRequest req) {
        return R.success(studio3dService.updateRenderJobStatus(id, req));
    }

    /**
     * 上传单个渲染产物文件至 MinIO 并绑定到任务对应槽位
     *
     * @param id            渲染任务主键 ID
     * @param kind          产物类型：final_video / previs_video / depth_video / depth_frame0
     * @param file          视频或图片文件
     * @param label         可选展示名称
     * @param markSucceeded 上传后是否同步将任务标记为已完成
     * @return 更新后的渲染任务视图
     */
    @PostMapping(value = "/renders/{id}/outputs/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<Studio3dRenderJobVO> uploadRenderOutput(
            @PathVariable Long id,
            @RequestParam("kind") String kind,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "label", required = false) String label,
            @RequestParam(value = "markSucceeded", defaultValue = "false") boolean markSucceeded) {
        return R.success(studio3dService.uploadRenderOutput(id, kind, file, label, markSucceeded));
    }

    /**
     * 将 3D 渲染产物一键回写到目标作品的分镜镜头抽卡池（Takes）
     *
     * @param id  渲染任务主键 ID
     * @param req 回写目标与槽位选项
     * @return 回写结果（包含 job、shot、pushedCount）
     */
    @PostMapping("/renders/{id}/push-to-storyboard")
    public R<Map<String, Object>> pushToStoryboard(
            @PathVariable Long id,
            @RequestBody @Valid Studio3dPushToStoryboardRequest req) {
        return R.success(studio3dService.pushOutputsToStoryboard(id, req));
    }

    /**
     * 删除一条 3D 渲染任务记录
     *
     * @param id 渲染任务主键 ID
     * @return 空成功响应
     */
    @DeleteMapping("/renders/{id}")
    public R<Void> deleteRenderJob(@PathVariable Long id) {
        studio3dService.deleteRenderJob(id);
        return R.success();
    }
}
