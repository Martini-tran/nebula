package com.nebula.scribe.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.nebula.common.core.domain.R;
import com.nebula.scribe.dto.LoreRelationSaveRequest;
import com.nebula.scribe.service.ScribeRelationService;
import com.nebula.scribe.vo.LoreRelationVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 作者端人物与设定关系边控制器
 * 1. 提供作品下人物关系网与设定全图谱关系边的查询、新建和删除接口
 * 2. 路由对齐前端 {@code /scribe/works/{workId}/relations}
 *
 * @date: 2026-12-26 17:19:00
 * @author xiangqian
 */
@RestController
@RequestMapping("/works/{workId}/relations")
@SaCheckLogin
@RequiredArgsConstructor
public class RelationController {

    /**
     * 关系边业务服务
     */
    private final ScribeRelationService relationService;

    /**
     * 获取作品下的全部关系边
     *
     * @param workId 作品ID
     * @return 关系边列表
     */
    @GetMapping
    public R<List<LoreRelationVO>> list(@PathVariable Long workId) {
        return R.success(relationService.list(workId));
    }

    /**
     * 新建一条人物或设定关系边
     *
     * @param workId 作品ID
     * @param req    关系边保存请求体
     * @return 创建后的关系边
     */
    @PostMapping
    public R<LoreRelationVO> create(@PathVariable Long workId,
                                    @RequestBody @Valid LoreRelationSaveRequest req) {
        return R.success(relationService.create(workId, req));
    }

    /**
     * 删除指定关系边
     *
     * @param workId     作品ID
     * @param relationId 关系边ID
     * @return 空成功响应
     */
    @DeleteMapping("/{relationId}")
    public R<Void> delete(@PathVariable Long workId, @PathVariable Long relationId) {
        relationService.delete(workId, relationId);
        return R.success();
    }
}
