package com.nebula.scribe.service;

import com.nebula.scribe.dto.IdeaCreateRequest;
import com.nebula.scribe.dto.IdeaMergeRequest;
import com.nebula.scribe.dto.IdeaNoteAppendRequest;
import com.nebula.scribe.dto.IdeaPromotionRecordRequest;
import com.nebula.scribe.dto.IdeaUpdateRequest;
import com.nebula.scribe.vo.IdeaVO;

import java.util.List;

/**
 * 写作台灵感池业务服务接口
 * 1. 管理作者全局及作品关联的零散灵感，支持四级成熟度流转、孵化追记、AI 追问、碰撞合并与转正记录
 * 2. 严格按作者身份隔离数据，并兼容管理员跨作者协作场景
 *
 * @date: 2026-12-31 15:42:00
 * @author xiangqian
 */
public interface ScribeIdeaService {

    /**
     * 按条件查询当前作者的灵感列表
     *
     * @param workId     可选作品ID筛选（与 standalone 互斥）
     * @param standalone 是否仅看未绑定作品的独立脑洞
     * @param maturity   可选成熟度筛选：seed/clue/scene/ready
     * @param kind       可选类型筛选：premise/plot/character/dialogue/world/memo
     * @param status     可选状态筛选：active/used/archived
     * @param keyword    可选关键词检索（匹配标题、正文、标签与追记）
     * @return 排序后的灵感列表（置顶优先，其后按最近更新时间倒序）
     */
    List<IdeaVO> list(Long workId, Boolean standalone, String maturity, String kind, String status, String keyword);

    /**
     * 查询单条灵感详情
     *
     * @param ideaId 灵感主键ID
     * @return 灵感视图
     */
    IdeaVO detail(Long ideaId);

    /**
     * 新建灵感（支持零摩擦捕获，分类留空时自动推断）
     *
     * @param req 新建请求
     * @return 创建后的灵感视图
     */
    IdeaVO create(IdeaCreateRequest req);

    /**
     * 局部更新灵感内容、分类、成熟度、状态或归属作品
     *
     * @param ideaId 灵感主键ID
     * @param req    更新请求
     * @return 更新后的灵感视图
     */
    IdeaVO update(Long ideaId, IdeaUpdateRequest req);

    /**
     * 逻辑删除灵感条目
     *
     * @param ideaId 灵感主键ID
     */
    void delete(Long ideaId);

    /**
     * 将灵感的成熟度推进一级（seed → clue → scene → ready）
     *
     * @param ideaId 灵感主键ID
     * @return 更新后的灵感视图
     */
    IdeaVO advanceMaturity(Long ideaId);

    /**
     * 追加一条孵化追记或 AI 追问，可选同时推进成熟度
     *
     * @param ideaId 灵感主键ID
     * @param req    追记请求
     * @return 更新后的灵感视图
     */
    IdeaVO appendNote(Long ideaId, IdeaNoteAppendRequest req);

    /**
     * 移除指定孵化追记
     *
     * @param ideaId 灵感主键ID
     * @param noteId 追记唯一标识
     * @return 更新后的灵感视图
     */
    IdeaVO removeNote(Long ideaId, String noteId);

    /**
     * 为当前灵感生成一句引导式 AI 追问并追加到孵化记录
     *
     * @param ideaId 灵感主键ID
     * @return 追加追问后的灵感视图
     */
    IdeaVO nudge(Long ideaId);

    /**
     * 记录一次转正沉淀去向，并自动将灵感状态推进为已采用（used）与可写（ready）
     *
     * @param ideaId 灵感主键ID
     * @param req    转正记录请求
     * @return 更新后的灵感视图
     */
    IdeaVO recordPromotion(Long ideaId, IdeaPromotionRecordRequest req);

    /**
     * 将 2 条及以上零散灵感碰撞合并为一条更成熟的新想法
     *
     * @param req 合并请求
     * @return 新建的融合灵感视图
     */
    IdeaVO merge(IdeaMergeRequest req);
}
