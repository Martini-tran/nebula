package com.nebula.scribe.service;

import com.nebula.scribe.dto.Studio3dProjectSaveRequest;
import com.nebula.scribe.dto.Studio3dPushToStoryboardRequest;
import com.nebula.scribe.dto.Studio3dRenderCreateRequest;
import com.nebula.scribe.dto.Studio3dRenderStatusRequest;
import com.nebula.scribe.dto.Studio3dShotSaveRequest;
import com.nebula.scribe.vo.Studio3dProjectVO;
import com.nebula.scribe.vo.Studio3dRenderJobVO;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 3D 制片工坊核心服务接口
 * 1. 管理 3D 场景工程、模型库资产绑定、{@code .blend} 工程文件归档与 3D 镜头帧区间编排
 * 2. 管理双路线（Blender 3D 直出 / Depth 预演+AI 重绘）渲染任务队列、MinIO 产物上传与一键回写分镜抽卡池
 *
 * @date: 2026-12-31 18:22:00
 * @author xiangqian
 */
public interface ScribeStudio3dService {

    /**
     * 查询当前作者名下的 3D 场景工程列表（含各工程已编排的 3D 镜头）
     *
     * @param pipelineMode 可选出片路线筛选（blender_direct / depth_ai_restyle）
     * @param workId       可选关联作品 ID 筛选
     * @param keyword      可选关键词搜索（匹配工程名、说明、工程文件名与绑定模型名）
     * @return 按更新时间倒序排列的 3D 场景工程列表
     */
    List<Studio3dProjectVO> listProjects(String pipelineMode, Long workId, String keyword);

    /**
     * 查询单个 3D 场景工程详情
     *
     * @param id 3D 场景工程主键 ID
     * @return 3D 场景工程详情视图
     */
    Studio3dProjectVO getProject(Long id);

    /**
     * 新建 3D 场景工程
     *
     * @param req 创建请求体
     * @return 新建后的 3D 场景工程视图
     */
    Studio3dProjectVO createProject(Studio3dProjectSaveRequest req);

    /**
     * 更新 3D 场景工程元信息与绑定资产清单
     *
     * @param id  3D 场景工程主键 ID
     * @param req 更新请求体
     * @return 更新后的 3D 场景工程视图
     */
    Studio3dProjectVO updateProject(Long id, Studio3dProjectSaveRequest req);

    /**
     * 逻辑删除 3D 场景工程并级联清理下属 3D 镜头
     *
     * @param id 3D 场景工程主键 ID
     */
    void deleteProject(Long id);

    /**
     * 上传并归档 {@code .blend} 或打包工程文件到对象存储
     *
     * @param projectId 3D 场景工程主键 ID
     * @param file      工程文件（.blend / .zip）
     * @return 更新后的 3D 场景工程视图
     */
    Studio3dProjectVO uploadBlendFile(Long projectId, MultipartFile file);

    /**
     * 在 3D 场景工程下新增一条 3D 镜头编排
     *
     * @param projectId 3D 场景工程主键 ID
     * @param req       镜头保存请求体
     * @return 更新后的 3D 场景工程视图
     */
    Studio3dProjectVO addShot(Long projectId, Studio3dShotSaveRequest req);

    /**
     * 更新 3D 场景工程内的单条镜头配置
     *
     * @param projectId 3D 场景工程主键 ID
     * @param shotId    3D 镜头主键 ID
     * @param req       镜头保存请求体
     * @return 更新后的 3D 场景工程视图
     */
    Studio3dProjectVO updateShot(Long projectId, Long shotId, Studio3dShotSaveRequest req);

    /**
     * 删除 3D 场景工程内的单条镜头
     *
     * @param projectId 3D 场景工程主键 ID
     * @param shotId    3D 镜头主键 ID
     * @return 更新后的 3D 场景工程视图
     */
    Studio3dProjectVO deleteShot(Long projectId, Long shotId);

    /**
     * 查询当前作者名下的 3D 渲染与出片任务队列
     *
     * @param pipelineMode 可选出片路线筛选
     * @param status       可选任务状态筛选
     * @param projectId    可选 3D 工程 ID 筛选
     * @return 按创建时间倒序排列的渲染任务列表
     */
    List<Studio3dRenderJobVO> listRenderJobs(String pipelineMode, String status, Long projectId);

    /**
     * 新建一条 3D 渲染与出片任务并按路线初始化期望产物槽位
     *
     * @param req 创建请求体
     * @return 新建后的渲染任务视图
     */
    Studio3dRenderJobVO createRenderJob(Studio3dRenderCreateRequest req);

    /**
     * 更新 3D 渲染任务状态、进度百分比与错误信息
     *
     * @param jobId 渲染任务主键 ID
     * @param req   状态更新请求体
     * @return 更新后的渲染任务视图
     */
    Studio3dRenderJobVO updateRenderJobStatus(Long jobId, Studio3dRenderStatusRequest req);

    /**
     * 上传单个渲染产物（成片视频、灰模预演、深度视频或首帧深度图）至 MinIO 并写入任务产物清单
     *
     * @param jobId         渲染任务主键 ID
     * @param kind          产物类型：final_video / previs_video / depth_video / depth_frame0
     * @param file          二进制媒体文件（MP4/WebM/MOV 或 PNG/JPEG/WebP）
     * @param label         可选自定义展示标签
     * @param markSucceeded 上传后是否同步将任务标记为已完成（100%）
     * @return 更新后的渲染任务视图
     */
    Studio3dRenderJobVO uploadRenderOutput(Long jobId,
                                           String kind,
                                           MultipartFile file,
                                           String label,
                                           boolean markSucceeded);

    /**
     * 将 3D 渲染任务中已归档 MinIO 的产物一键回写到目标作品分镜镜头的抽卡池（Takes）
     *
     * @param jobId 渲染任务主键 ID
     * @param req   回写目标与槽位选项请求体
     * @return 包含更新后的渲染任务（job）、最新分镜镜头（shot）及投递数量（pushedCount）的回执映射
     */
    Map<String, Object> pushOutputsToStoryboard(Long jobId, Studio3dPushToStoryboardRequest req);

    /**
     * 逻辑删除一条 3D 渲染任务记录
     *
     * @param jobId 渲染任务主键 ID
     */
    void deleteRenderJob(Long jobId);
}
