package com.nebula.scribe.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.nebula.common.core.domain.R;
import com.nebula.scribe.dto.IdeaCreateRequest;
import com.nebula.scribe.dto.IdeaMergeRequest;
import com.nebula.scribe.dto.IdeaNoteAppendRequest;
import com.nebula.scribe.dto.IdeaPromotionRecordRequest;
import com.nebula.scribe.dto.IdeaUpdateRequest;
import com.nebula.scribe.service.ScribeIdeaService;
import com.nebula.scribe.vo.IdeaVO;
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
 * 作者端灵感池控制器
 * 1. 提供灵感条目的列表筛选、零摩擦捕获、局部编辑、逻辑删除及成熟度推进接口
 * 2. 提供孵化追记维护、AI 追问生成、多条灵感碰撞合并与转正沉淀回写能力
 *
 * @date: 2026-12-31 15:44:00
 * @author xiangqian
 */
@RestController
@RequestMapping("/ideas")
@SaCheckLogin
@RequiredArgsConstructor
public class IdeaController {

    /**
     * 灵感池业务服务
     */
    private final ScribeIdeaService ideaService;

    /**
     * 按归属作品、独立脑洞、成熟度、类型、状态与关键词查询灵感列表
     *
     * @param workId     可选作品ID
     * @param standalone 是否仅看未绑定作品的独立脑洞
     * @param maturity   可选成熟度筛选
     * @param kind       可选类型筛选
     * @param status     可选状态筛选
     * @param keyword    可选关键词
     * @return 灵感列表
     */
    @GetMapping
    public R<List<IdeaVO>> list(@RequestParam(required = false) Long workId,
                                @RequestParam(required = false) Boolean standalone,
                                @RequestParam(required = false) String maturity,
                                @RequestParam(required = false) String kind,
                                @RequestParam(required = false) String status,
                                @RequestParam(required = false) String keyword) {
        return R.success(ideaService.list(workId, standalone, maturity, kind, status, keyword));
    }

    /**
     * 查询单条灵感详情
     *
     * @param ideaId 灵感主键ID
     * @return 灵感视图
     */
    @GetMapping("/{ideaId}")
    public R<IdeaVO> detail(@PathVariable Long ideaId) {
        return R.success(ideaService.detail(ideaId));
    }

    /**
     * 快速新建灵感（支持零摩擦捕获）
     *
     * @param req 新建请求
     * @return 新建后的灵感视图
     */
    @PostMapping
    public R<IdeaVO> create(@RequestBody @Valid IdeaCreateRequest req) {
        return R.success(ideaService.create(req));
    }

    /**
     * 更新灵感内容、成熟度、状态或归属作品
     *
     * @param ideaId 灵感主键ID
     * @param req    更新请求
     * @return 更新后的灵感视图
     */
    @PutMapping("/{ideaId}")
    public R<IdeaVO> update(@PathVariable Long ideaId, @RequestBody @Valid IdeaUpdateRequest req) {
        return R.success(ideaService.update(ideaId, req));
    }

    /**
     * 删除灵感（移入回收站）
     *
     * @param ideaId 灵感主键ID
     * @return 空成功响应
     */
    @DeleteMapping("/{ideaId}")
    public R<Void> delete(@PathVariable Long ideaId) {
        ideaService.delete(ideaId);
        return R.success();
    }

    /**
     * 将灵感成熟度推进一级
     *
     * @param ideaId 灵感主键ID
     * @return 更新后的灵感视图
     */
    @PostMapping("/{ideaId}/advance")
    public R<IdeaVO> advance(@PathVariable Long ideaId) {
        return R.success(ideaService.advanceMaturity(ideaId));
    }

    /**
     * 追加孵化追记或追问记录
     *
     * @param ideaId 灵感主键ID
     * @param req    追记请求
     * @return 更新后的灵感视图
     */
    @PostMapping("/{ideaId}/notes")
    public R<IdeaVO> appendNote(@PathVariable Long ideaId, @RequestBody @Valid IdeaNoteAppendRequest req) {
        return R.success(ideaService.appendNote(ideaId, req));
    }

    /**
     * 删除指定孵化追记
     *
     * @param ideaId 灵感主键ID
     * @param noteId 追记唯一标识
     * @return 更新后的灵感视图
     */
    @DeleteMapping("/{ideaId}/notes/{noteId}")
    public R<IdeaVO> removeNote(@PathVariable Long ideaId, @PathVariable String noteId) {
        return R.success(ideaService.removeNote(ideaId, noteId));
    }

    /**
     * 触发 AI 追问并写入孵化记录
     *
     * @param ideaId 灵感主键ID
     * @return 追加追问后的灵感视图
     */
    @PostMapping("/{ideaId}/nudge")
    public R<IdeaVO> nudge(@PathVariable Long ideaId) {
        return R.success(ideaService.nudge(ideaId));
    }

    /**
     * 记录转正沉淀去向并标记为已采用
     *
     * @param ideaId 灵感主键ID
     * @param req    转正记录请求
     * @return 更新后的灵感视图
     */
    @PostMapping("/{ideaId}/promotions")
    public R<IdeaVO> recordPromotion(@PathVariable Long ideaId, @RequestBody @Valid IdeaPromotionRecordRequest req) {
        return R.success(ideaService.recordPromotion(ideaId, req));
    }

    /**
     * 碰撞合并多条零散灵感
     *
     * @param req 合并请求
     * @return 新建的融合灵感视图
     */
    @PostMapping("/merge")
    public R<IdeaVO> merge(@RequestBody @Valid IdeaMergeRequest req) {
        return R.success(ideaService.merge(req));
    }
}
