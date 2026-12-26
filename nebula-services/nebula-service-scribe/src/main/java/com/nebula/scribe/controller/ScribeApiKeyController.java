package com.nebula.scribe.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.nebula.common.core.domain.R;
import com.nebula.scribe.dto.ScribeApiKeyCreateRequest;
import com.nebula.scribe.dto.ScribeApiKeyStatusRequest;
import com.nebula.scribe.service.ScribeApiKeyService;
import com.nebula.scribe.vo.ScribeApiKeyCreatedVO;
import com.nebula.scribe.vo.ScribeApiKeyVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 作者端写作台 SK（API Key）自助管理控制器
 * 1. 仅面向登录态作者开放（刻意不标注 {@code @SaCheckApiKey}，禁止用 SK 递归签发或修改 SK）
 * 2. 提供写作台专属 SK 的查询、签发、启停与吊销接口，供前台「MCP 接入」页直接使用
 *
 * @date: 2026-12-26 18:16:00
 * @author xiangqian
 */
@RestController
@RequestMapping("/api-keys")
@SaCheckLogin
@RequiredArgsConstructor
public class ScribeApiKeyController {

    /**
     * 写作台自助 SK 管理服务
     */
    private final ScribeApiKeyService apiKeyService;

    /**
     * 查询当前登录作者的全部写作台 SK（脱敏展示）
     *
     * @return SK 列表
     */
    @GetMapping
    public R<List<ScribeApiKeyVO>> listMine() {
        return R.success(apiKeyService.listMine());
    }

    /**
     * 签发一把新的写作台 SK（仅当次返回明文）
     *
     * @param req 创建请求体
     * @return 创建成功响应（含明文 SK）
     */
    @PostMapping
    public R<ScribeApiKeyCreatedVO> createMine(@RequestBody @Valid ScribeApiKeyCreateRequest req) {
        return R.success(apiKeyService.createMine(req));
    }

    /**
     * 启用或禁用当前作者名下的指定 SK
     *
     * @param id  密钥ID
     * @param req 状态切换请求体
     * @return 空成功响应
     */
    @PutMapping("/{id}/status")
    public R<Void> updateStatus(@PathVariable Long id, @RequestBody @Valid ScribeApiKeyStatusRequest req) {
        apiKeyService.updateStatus(id, req.getStatus());
        return R.success();
    }

    /**
     * 吊销并删除当前作者名下的指定 SK
     *
     * @param id 密钥ID
     * @return 空成功响应
     */
    @DeleteMapping("/{id}")
    public R<Void> revoke(@PathVariable Long id) {
        apiKeyService.revoke(id);
        return R.success();
    }
}
