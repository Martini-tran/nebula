package com.nebula.scribe.service;

import com.nebula.scribe.dto.CastingGroupSaveRequest;
import com.nebula.scribe.dto.CastingGroupUpdateRequest;
import com.nebula.scribe.dto.CastingImageReorderRequest;
import com.nebula.scribe.dto.CastingImageUpdateRequest;
import com.nebula.scribe.dto.CastingImagesBatchAddRequest;
import com.nebula.scribe.dto.CharacterVoiceSaveRequest;
import com.nebula.scribe.dto.WorkStyleBibleSaveRequest;
import com.nebula.scribe.vo.CastingGroupVO;
import com.nebula.scribe.vo.CharacterVoiceVO;
import com.nebula.scribe.vo.WorkStyleBibleVO;

import java.util.List;

/**
 * 视觉定妆（图集组、组内多图、画风圣经、角色音色）服务接口
 * 1. 管理人物、场景与道具的一组多张定妆参考图
 * 2. 管理作品级全剧画风圣经与角色音色档案
 *
 * @date: 2026-12-26 17:26:00
 * @author xiangqian
 */
public interface ScribeCastingService {

    /**
     * 获取作品下的全部视觉定妆图集组（可按设定条目筛选）
     *
     * @param workId      作品ID
     * @param characterId 可选设定条目ID（人物/场景/道具）
     * @return 含组内有序参考图的图集组列表
     */
    List<CastingGroupVO> listGroups(Long workId, Long characterId);

    /**
     * 新建视觉定妆图集组
     *
     * @param workId 作品ID
     * @param req    创建请求体
     * @return 创建后的图集组视图
     */
    CastingGroupVO createGroup(Long workId, CastingGroupSaveRequest req);

    /**
     * 局部更新视觉定妆图集组信息（含锁定定妆与切换默认组）
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @param req     更新请求体
     * @return 更新后的图集组视图
     */
    CastingGroupVO updateGroup(Long workId, Long groupId, CastingGroupUpdateRequest req);

    /**
     * 逻辑删除视觉定妆图集组及其组内参考图
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     */
    void deleteGroup(Long workId, Long groupId);

    /**
     * 向指定定妆图集组批量添加多张参考图
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @param req     批量添加图片请求体
     * @return 更新后的图集组视图（含最新图片列表）
     */
    CastingGroupVO addImages(Long workId, Long groupId, CastingImagesBatchAddRequest req);

    /**
     * 更新组内单张参考图元信息（视角、标题、备注、主参考图）
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @param imageId 参考图ID
     * @param req     更新请求体
     * @return 更新后的图集组视图
     */
    CastingGroupVO updateImage(Long workId, Long groupId, Long imageId, CastingImageUpdateRequest req);

    /**
     * 移除组内单张参考图（若为主图则自动递补下一张为主图）
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @param imageId 参考图ID
     * @return 更新后的图集组视图
     */
    CastingGroupVO deleteImage(Long workId, Long groupId, Long imageId);

    /**
     * 重排定妆组内参考图顺序
     *
     * @param workId  作品ID
     * @param groupId 图集组ID
     * @param req     重排请求体
     * @return 重排后的图集组视图
     */
    CastingGroupVO reorderImages(Long workId, Long groupId, CastingImageReorderRequest req);

    /**
     * 获取作品的全剧画风圣经（尚未配置时返回默认模板）
     *
     * @param workId 作品ID
     * @return 全剧画风圣经视图
     */
    WorkStyleBibleVO getStyleBible(Long workId);

    /**
     * 保存作品的全剧画风圣经（不存在则新建，存在则覆盖更新）
     *
     * @param workId 作品ID
     * @param req    保存请求体
     * @return 保存后的画风圣经视图
     */
    WorkStyleBibleVO saveStyleBible(Long workId, WorkStyleBibleSaveRequest req);

    /**
     * 获取作品下的全部角色音色档案
     *
     * @param workId 作品ID
     * @return 角色音色档案列表
     */
    List<CharacterVoiceVO> listVoices(Long workId);

    /**
     * 保存指定角色的音色档案（不存在则新建，存在则更新）
     *
     * @param workId      作品ID
     * @param characterId 角色设定条目ID
     * @param req         音色保存请求体
     * @return 保存后的音色视图
     */
    CharacterVoiceVO saveVoice(Long workId, Long characterId, CharacterVoiceSaveRequest req);
}
