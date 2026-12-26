package com.nebula.scribe.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.nebula.common.core.domain.R;
import com.nebula.scribe.dto.CastingGroupSaveRequest;
import com.nebula.scribe.dto.CastingGroupUpdateRequest;
import com.nebula.scribe.dto.CastingImageReorderRequest;
import com.nebula.scribe.dto.CastingImageUpdateRequest;
import com.nebula.scribe.dto.CastingImagesBatchAddRequest;
import com.nebula.scribe.dto.CharacterVoiceSaveRequest;
import com.nebula.scribe.dto.WorkStyleBibleSaveRequest;
import com.nebula.scribe.service.ScribeCastingService;
import com.nebula.scribe.vo.CastingGroupVO;
import com.nebula.scribe.vo.CharacterVoiceVO;
import com.nebula.scribe.vo.WorkStyleBibleVO;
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

/**
 * 作者端视觉定妆控制器
 * 1. 提供定妆图集组及组内多张参考图的完整 CRUD 与重排接口
 * 2. 提供全剧画风圣经与角色音色档案读写接口，路由与前端 {@code casting.ts} 一一对应
 *
 * @date: 2026-12-26 17:26:00
 * @author xiangqian
 */
@RestController
@RequestMapping("/works/{workId}")
@SaCheckLogin
@RequiredArgsConstructor
public class CastingController {

    /**
     * 视觉定妆业务服务
     */
    private final ScribeCastingService castingService;

    /**
     * 查询作品下的视觉定妆图集组列表（可按设定条目筛选）
     *
     * @param workId      作品ID
     * @param characterId 可选设定条目ID
     * @return 定妆图集组列表
     */
    @GetMapping("/character-image-groups")
    public R<List<CastingGroupVO>> listGroups(@PathVariable Long workId,
                                              @RequestParam(required = false) Long characterId) {
        return R.success(castingService.listGroups(workId, characterId));
    }

    /**
     * 新建视觉定妆图集组
     *
     * @param workId 作品ID
     * @param req    创建请求体
     * @return 新建后的图集组
     */
    @PostMapping("/character-image-groups")
    public R<CastingGroupVO> createGroup(@PathVariable Long workId,
                                         @RequestBody @Valid CastingGroupSaveRequest req) {
        return R.success(castingService.createGroup(workId, req));
    }

    /**
     * 更新视觉定妆图集组（支持局部字段修改）
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @param req     更新请求体
     * @return 更新后的图集组
     */
    @PutMapping("/character-image-groups/{groupId}")
    public R<CastingGroupVO> updateGroup(@PathVariable Long workId,
                                         @PathVariable Long groupId,
                                         @RequestBody @Valid CastingGroupUpdateRequest req) {
        return R.success(castingService.updateGroup(workId, groupId, req));
    }

    /**
     * 删除视觉定妆图集组及其组内参考图
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @return 空成功响应
     */
    @DeleteMapping("/character-image-groups/{groupId}")
    public R<Void> deleteGroup(@PathVariable Long workId, @PathVariable Long groupId) {
        castingService.deleteGroup(workId, groupId);
        return R.success();
    }

    /**
     * 向指定定妆组批量添加多张参考图
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @param req     批量添加图片请求体
     * @return 更新后的图集组
     */
    @PostMapping("/character-image-groups/{groupId}/images")
    public R<CastingGroupVO> addImages(@PathVariable Long workId,
                                       @PathVariable Long groupId,
                                       @RequestBody @Valid CastingImagesBatchAddRequest req) {
        return R.success(castingService.addImages(workId, groupId, req));
    }

    /**
     * 更新组内单张参考图元信息
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @param imageId 参考图ID
     * @param req     更新请求体
     * @return 更新后的图集组
     */
    @PutMapping("/character-image-groups/{groupId}/images/{imageId}")
    public R<CastingGroupVO> updateImage(@PathVariable Long workId,
                                         @PathVariable Long groupId,
                                         @PathVariable Long imageId,
                                         @RequestBody @Valid CastingImageUpdateRequest req) {
        return R.success(castingService.updateImage(workId, groupId, imageId, req));
    }

    /**
     * 移除组内单张参考图
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @param imageId 参考图ID
     * @return 更新后的图集组
     */
    @DeleteMapping("/character-image-groups/{groupId}/images/{imageId}")
    public R<CastingGroupVO> deleteImage(@PathVariable Long workId,
                                         @PathVariable Long groupId,
                                         @PathVariable Long imageId) {
        return R.success(castingService.deleteImage(workId, groupId, imageId));
    }

    /**
     * 重排定妆组内参考图顺序
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @param req     重排请求体
     * @return 重排后的图集组
     */
    @PutMapping("/character-image-groups/{groupId}/images/reorder")
    public R<CastingGroupVO> reorderImages(@PathVariable Long workId,
                                           @PathVariable Long groupId,
                                           @RequestBody @Valid CastingImageReorderRequest req) {
        return R.success(castingService.reorderImages(workId, groupId, req));
    }

    /**
     * 获取作品的全剧画风圣经
     *
     * @param workId 作品ID
     * @return 全剧画风圣经视图
     */
    @GetMapping("/style-bible")
    public R<WorkStyleBibleVO> getStyleBible(@PathVariable Long workId) {
        return R.success(castingService.getStyleBible(workId));
    }

    /**
     * 保存作品的全剧画风圣经
     *
     * @param workId 作品ID
     * @param req    保存请求体
     * @return 保存后的画风圣经视图
     */
    @PutMapping("/style-bible")
    public R<WorkStyleBibleVO> saveStyleBible(@PathVariable Long workId,
                                              @RequestBody @Valid WorkStyleBibleSaveRequest req) {
        return R.success(castingService.saveStyleBible(workId, req));
    }

    /**
     * 获取作品下的全部角色音色档案
     *
     * @param workId 作品ID
     * @return 角色音色列表
     */
    @GetMapping("/character-voices")
    public R<List<CharacterVoiceVO>> listVoices(@PathVariable Long workId) {
        return R.success(castingService.listVoices(workId));
    }

    /**
     * 保存指定角色的音色档案
     *
     * @param workId      作品ID
     * @param characterId 角色设定条目ID
     * @param req         音色保存请求体
     * @return 保存后的音色视图
     */
    @PutMapping("/character-voices/{characterId}")
    public R<CharacterVoiceVO> saveVoice(@PathVariable Long workId,
                                         @PathVariable Long characterId,
                                         @RequestBody @Valid CharacterVoiceSaveRequest req) {
        return R.success(castingService.saveVoice(workId, characterId, req));
    }
}
