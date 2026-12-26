package com.nebula.scribe.service.impl;

import cn.dev33.satoken.apikey.model.ApiKeyModel;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.crypto.AesUtil;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.dto.ScribeApiKeyCreateRequest;
import com.nebula.scribe.mapper.ScribeApiKeyMapper;
import com.nebula.scribe.vo.ScribeApiKeyCreatedVO;
import com.nebula.system.entity.SysApiKey;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 作者自助 SK（API Key）管理服务单元测试
 * 1. 验证自助签发默认写入 4 项写作台 Scope、AES 加密落库、返回脱敏掩码与一次性明文并同步缓存
 * 2. 验证严禁越权签发非写作台 Scope（如 system:*）以及启停/吊销同步清理缓存逻辑
 *
 * @date: 2026-12-26 18:16:00
 * @author xiangqian
 */
class ScribeApiKeyServiceImplTest {

    private static final String TEST_SECRET = "test-scribe-api-key-secret";

    private ScribeApiKeyMapper mapper;
    private List<ApiKeyModel> savedModels;
    private List<String> deletedKeys;
    private ScribeApiKeyServiceImpl service;

    /**
     * 初始化 MyBatis-Plus 实体元数据
     */
    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, SysApiKey.class);
    }

    /**
     * 每个用例前初始化登录作者与打桩缓存回调
     */
    @BeforeEach
    void setUp() {
        mapper = mock(ScribeApiKeyMapper.class);
        savedModels = new ArrayList<>();
        deletedKeys = new ArrayList<>();
        service = new ScribeApiKeyServiceImpl(mapper, TEST_SECRET) {
            @Override
            protected String generatePlainKey(Long userId) {
                return "AK-testplainkey1234567890";
            }

            @Override
            protected void saveToCache(ApiKeyModel model) {
                savedModels.add(model);
            }

            @Override
            protected void deleteFromCache(String plainKey) {
                deletedKeys.add(plainKey);
            }
        };
        UserContext.set(42L, "author", Collections.emptyList(), Collections.emptyList());
        when(mapper.selectList(any(Wrapper.class))).thenReturn(List.of());
    }

    /**
     * 清理登录上下文
     */
    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    /**
     * 验证签发写作台 SK 时默认授予全部 4 项 scribe Scope、密文落库并同步写入缓存
     */
    @Test
    void createMineEncryptsAndSyncsCache() {
        doAnswer(inv -> {
            inv.<SysApiKey>getArgument(0).setId(9001L);
            return 1;
        }).when(mapper).insert(any(SysApiKey.class));

        ScribeApiKeyCreateRequest req = new ScribeApiKeyCreateRequest();
        req.setName("本地 Claude Code");
        req.setExpireDays(90);

        ScribeApiKeyCreatedVO vo = service.createMine(req);

        assertEquals("9001", vo.getId());
        assertEquals("AK-testplainkey1234567890", vo.getApiKey());
        assertEquals(4, vo.getScopes().size());
        assertEquals(1, savedModels.size());
        assertTrue(savedModels.getFirst().getIsValid());

        ArgumentCaptor<SysApiKey> captor = ArgumentCaptor.forClass(SysApiKey.class);
        verify(mapper).insert(captor.capture());
        assertNotEquals("AK-testplainkey1234567890", captor.getValue().getApiKey());
        assertEquals("AK-testplainkey1234567890", AesUtil.decrypt(captor.getValue().getApiKey(), TEST_SECRET));
    }

    /**
     * 验证越权尝试签发管理端权限码时被 403 拒绝
     */
    @Test
    void createMineRejectsNonScribeScope() {
        ScribeApiKeyCreateRequest req = new ScribeApiKeyCreateRequest();
        req.setName("恶意密钥");
        req.setScopes(List.of("scribe:read", "system:api-key:add"));

        BizException ex = assertThrows(BizException.class, () -> service.createMine(req));
        assertEquals(HttpStatus.FORBIDDEN, ex.getCode());
    }

    /**
     * 验证禁用与吊销写作台 SK 时同步更新与清理缓存
     */
    @Test
    void updateStatusAndRevokeSyncCache() {
        SysApiKey stored = new SysApiKey();
        stored.setId(9001L);
        stored.setUserId(42L);
        stored.setName("本地写作机");
        stored.setApiKey(AesUtil.encrypt("AK-testplainkey1234567890", TEST_SECRET));
        stored.setKeyMask("AK-test****7890");
        stored.setScopes("scribe:read,scribe:chapter:write");
        stored.setStatus(1);
        when(mapper.selectOne(any(Wrapper.class))).thenReturn(stored);

        service.updateStatus(9001L, 0);
        assertEquals(1, savedModels.size());
        assertFalse(savedModels.getFirst().getIsValid());

        service.revoke(9001L);
        verify(mapper).deleteById(9001L);
        assertEquals(List.of("AK-testplainkey1234567890"), deletedKeys);
    }
}
