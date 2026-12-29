package com.nebula.scribe.service;

import com.nebula.scribe.dto.ScribeApiKeyCreateRequest;
import com.nebula.scribe.vo.ScribeApiKeyCreatedVO;
import com.nebula.scribe.vo.ScribeApiKeyVO;

import java.util.List;

/**
 * 作者自助 SK（API Key）管理服务接口
 * 1. 仅管理当前登录作者本人的写作台密钥，与 {@code sys_api_key} 表和 Sa-Token Redis 缓存双向同步
 * 2. 严格限制自助签发范围在 {@code scribe:*} 白名单内，杜绝越权签发管理端权限
 *
 * @date: 2026-12-26 18:16:00
 * @author xiangqian
 */
public interface ScribeApiKeyService {

    /**
     * 列出当前登录作者的全部写作台 SK（仅返回脱敏掩码）
     *
     * @return SK 列表
     */
    List<ScribeApiKeyVO> listMine();

    /**
     * 为当前登录作者签发一把新的写作台 SK，并同步写入数据库与 Redis
     *
     * @param req 创建请求体
     * @return 包含一次性明文密钥的响应视图
     */
    ScribeApiKeyCreatedVO createMine(ScribeApiKeyCreateRequest req);

    /**
     * 为指定作者签发一把写作台 SK（供远程 MCP OAuth 2.0 换取 Bearer Access Token 内部调用）
     *
     * @param userId 作者用户ID
     * @param req    创建请求体
     * @return 包含一次性明文密钥的响应视图
     */
    default ScribeApiKeyCreatedVO createForUser(Long userId, ScribeApiKeyCreateRequest req) {
        return createMine(req);
    }

    /**
     * 启用或禁用当前登录作者名下的指定 SK，并同步更新 Redis 缓存
     *
     * @param id     密钥ID
     * @param status 目标状态：1启用、0禁用
     */
    void updateStatus(Long id, Integer status);

    /**
     * 吊销并逻辑删除当前登录作者名下的指定 SK，同时从 Redis 立即移除
     *
     * @param id 密钥ID
     */
    void revoke(Long id);
}
