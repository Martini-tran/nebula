package com.nebula.scribe.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.nebula.common.core.domain.R;
import com.nebula.scribe.dto.StoryboardEpisodeSaveRequest;
import com.nebula.scribe.dto.StoryboardEpisodeUpdateRequest;
import com.nebula.scribe.dto.StoryboardShotsSaveRequest;
import com.nebula.scribe.service.ScribeStoryboardService;
import com.nebula.scribe.vo.StoryboardEpisodeVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 作者端短剧分镜台控制器
 * 1. 提供分镜集的查询、按集按需加载、新建、局部更新与删除接口
 * 2. 提供整集镜头列表的原子保存接口，路由与前端 {@code storyboard.ts} 严格对齐
 *
 * @date: 2026-12-26 17:38:00
 * @author xiangqian
 */
@RestController
@RequestMapping("/works/{workId}/storyboard/episodes")
@SaCheckLogin
@RequiredArgsConstructor
public class StoryboardController {

    /**
     * 短剧分镜台业务服务
     */
    private final ScribeStoryboardService storyboardService;

    /**
     * 获取作品下的全部短剧分镜集（支持精简首屏模式：仅展开当前活跃单集的镜头明细）
     *
     * @param workId          作品ID
     * @param lite            是否启用精简首屏模式（默认 false，保持向后兼容）
     * @param activeEpisodeId 精简模式下期望优先展开的分镜集ID（可为空）
     * @return 分镜集视图列表
     */
    @GetMapping
    public R<List<StoryboardEpisodeVO>> listEpisodes(
            @PathVariable Long workId,
            @RequestParam(value = "lite", defaultValue = "false") boolean lite,
            @RequestParam(value = "activeEpisodeId", required = false) Long activeEpisodeId) {
        if (lite) {
            return R.success(storyboardService.listEpisodesLite(workId, activeEpisodeId));
        }
        return R.success(storyboardService.listEpisodes(workId));
    }

    /**
     * 获取单个短剧分镜集及其有序镜头明细（供前端切换剧集时按需懒加载）
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     * @return 完整分镜集视图
     */
    @GetMapping("/{episodeId}")
    public R<StoryboardEpisodeVO> getEpisode(@PathVariable Long workId, @PathVariable Long episodeId) {
        return R.success(storyboardService.getEpisode(workId, episodeId));
    }

    /**
     * 新建短剧分镜集
     *
     * @param workId 作品ID
     * @param req    创建请求体
     * @return 新建后的分镜集视图
     */
    @PostMapping
    public R<StoryboardEpisodeVO> createEpisode(@PathVariable Long workId,
                                                @RequestBody @Valid StoryboardEpisodeSaveRequest req) {
        return R.success(storyboardService.createEpisode(workId, req));
    }

    /**
     * 局部更新短剧分镜集基本信息
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     * @param req       更新请求体
     * @return 更新后的分镜集视图
     */
    @PutMapping("/{episodeId}")
    public R<StoryboardEpisodeVO> updateEpisode(@PathVariable Long workId,
                                                @PathVariable Long episodeId,
                                                @RequestBody @Valid StoryboardEpisodeUpdateRequest req) {
        return R.success(storyboardService.updateEpisode(workId, episodeId, req));
    }

    /**
     * 删除指定分镜集及其下镜头与发行记录
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     * @return 空成功响应
     */
    @DeleteMapping("/{episodeId}")
    public R<Void> deleteEpisode(@PathVariable Long workId, @PathVariable Long episodeId) {
        storyboardService.deleteEpisode(workId, episodeId);
        return R.success();
    }

    /**
     * 整集保存分镜镜头列表（增删改、重排与抽卡版本池变更统一走此原子接口）
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     * @param req       镜头列表请求体
     * @return 保存后的完整分镜集视图
     */
    @PutMapping("/{episodeId}/shots")
    public R<StoryboardEpisodeVO> saveEpisodeShots(@PathVariable Long workId,
                                                   @PathVariable Long episodeId,
                                                   @RequestBody @Valid StoryboardShotsSaveRequest req) {
        return R.success(storyboardService.saveEpisodeShots(workId, episodeId, req));
    }

    /**
     * 绑定或清除单集整集成片 MP4 直链（上传成片后回写或外部剪辑直链绑定）
     *
     * @param workId    作品ID
     * @param episodeId 分镜集ID
     * @param body      包含 finalVideoUrl 与可选 durationSec 的请求体
     * @return 更新后的分镜集视图
     */
    @PutMapping("/{episodeId}/final-video")
    public R<StoryboardEpisodeVO> saveFinalVideo(@PathVariable Long workId,
                                                 @PathVariable Long episodeId,
                                                 @RequestBody(required = false) Map<String, Object> body) {
        String url = body != null && body.get("finalVideoUrl") != null ? String.valueOf(body.get("finalVideoUrl")) : null;
        Integer durationSec = null;
        if (body != null && body.get("durationSec") instanceof Number n) {
            durationSec = n.intValue();
        }
        return R.success(storyboardService.saveFinalVideo(workId, episodeId, url, durationSec));
    }
}
