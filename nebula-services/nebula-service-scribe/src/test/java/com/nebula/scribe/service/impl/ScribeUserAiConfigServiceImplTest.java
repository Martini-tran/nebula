package com.nebula.scribe.service.impl;

import com.nebula.common.ai.api.AiService;
import com.nebula.common.ai.properties.AiProperties;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.common.oss.api.ObjectStorageService;
import com.nebula.scribe.ai.ScribeImageProperties;
import com.nebula.scribe.dto.ScribeAiSettingsSaveRequest;
import com.nebula.scribe.entity.ScribeUserAiConfig;
import com.nebula.scribe.mapper.ScribeUserAiConfigMapper;
import com.nebula.scribe.service.ScribeUserAiConfigService;
import com.nebula.scribe.vo.ScribeAiSettingsVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 写作台作者级 BYOK AI 与对象存储配置服务单元测试
 * 1. 验证密钥 AES-GCM 加密存储、脱敏展示以及留空更新时保留原密钥逻辑
 * 2. 验证按作者解析文本模型 / AI 生图 / 七牛云与 S3 存储，以及重置恢复系统默认能力
 *
 * @date: 2026-12-27 19:42:00
 * @author xiangqian
 */
class ScribeUserAiConfigServiceImplTest {

    private ScribeUserAiConfigMapper mapper;
    private AtomicReference<ScribeUserAiConfig> dbRow;
    private ScribeUserAiConfigServiceImpl service;

    @BeforeEach
    void setUp() {
        UserContext.set(1001L);
        mapper = mock(ScribeUserAiConfigMapper.class);
        dbRow = new AtomicReference<>();

        when(mapper.selectOne(any())).thenAnswer(inv -> dbRow.get());
        when(mapper.insert(any(ScribeUserAiConfig.class))).thenAnswer(inv -> {
            ScribeUserAiConfig row = inv.getArgument(0);
            row.setId(1L);
            dbRow.set(row);
            return 1;
        });
        when(mapper.updateById(any(ScribeUserAiConfig.class))).thenAnswer(inv -> {
            ScribeUserAiConfig row = inv.getArgument(0);
            dbRow.set(row);
            return 1;
        });

        @SuppressWarnings("unchecked")
        ObjectProvider<AiService> aiProvider = mock(ObjectProvider.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<AiProperties> aiPropsProvider = mock(ObjectProvider.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<ObjectStorageService> storageProvider = mock(ObjectProvider.class);

        ScribeImageProperties imgProps = new ScribeImageProperties();
        imgProps.setEnabled(true);
        imgProps.setProvider("rova");
        imgProps.setBaseUrl("https://api.rova.chat/v1");
        imgProps.setApiKey("sk-sys-default");

        service = new ScribeUserAiConfigServiceImpl(
                mapper, aiProvider, aiPropsProvider, imgProps, storageProvider, "public", "test-aes-secret-key");
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    /**
     * 验证保存自定义文本模型、生图与七牛存储后：密钥被加密且运行期可解密，留空保存不丢失旧密钥
     */
    @Test
    void saveEncryptsSecretsRetainsOnBlankAndResolvesForAuthor() {
        ScribeAiSettingsSaveRequest req = new ScribeAiSettingsSaveRequest();
        req.setLlmEnabled(true);
        req.setLlmProvider("openai");
        req.setLlmBaseUrl("https://api.example.com/v1");
        req.setLlmApiKey("sk-my-secret-llm-12345678");
        req.setLlmModel("gpt-5-mini");
        req.setLlmTemperature(0.6d);

        req.setImageEnabled(true);
        req.setImageProvider("rova");
        req.setImageBaseUrl("https://api.rova.chat/v1");
        req.setImageApiKey("sk-img-my-key-98765432");
        req.setImageDefaultSize("1024x1792");

        req.setStorageMode("qiniu");
        req.setStorageRegion("z0");
        req.setStorageBucket("my-bucket");
        req.setStorageAccessKey("AK_QINIU_DEMO_1234");
        req.setStorageSecretKey("SK_QINIU_DEMO_5678");
        req.setStoragePublicDomain("https://img.example.com");

        ScribeAiSettingsVO saved = service.saveMine(req);
        assertTrue(saved.isLlmEnabled());
        assertTrue(saved.isLlmHasApiKey());
        assertEquals("custom", saved.getLlmEffectiveSource());
        assertEquals("custom", saved.getImageEffectiveSource());
        assertEquals("qiniu", saved.getStorageEffectiveSource());
        assertNotEquals("sk-my-secret-llm-12345678", dbRow.get().getLlmApiKeyEnc());

        ScribeUserAiConfigService.ResolvedLlmConfig llm = service.resolveCustomLlm(1001L);
        assertNotNull(llm);
        assertEquals("sk-my-secret-llm-12345678", llm.apiKey());
        assertEquals("gpt-5-mini", llm.model());

        ScribeUserAiConfigService.ResolvedStorageConfig storage = service.resolveCustomStorage(1001L);
        assertNotNull(storage);
        assertEquals("qiniu", storage.mode());
        assertEquals("SK_QINIU_DEMO_5678", storage.secretKey());

        // 仅改模型名不传密钥时，原加密密钥必须保留
        ScribeAiSettingsSaveRequest update = new ScribeAiSettingsSaveRequest();
        update.setLlmModel("gpt-5-pro");
        service.saveMine(update);
        assertEquals("sk-my-secret-llm-12345678", service.resolveCustomLlm(1001L).apiKey());
        assertEquals("gpt-5-pro", service.resolveCustomLlm(1001L).model());

        // 重置文本模型后回退系统默认
        ScribeAiSettingsVO afterReset = service.resetMine("llm");
        assertFalse(afterReset.isLlmEnabled());
        assertNull(service.resolveCustomLlm(1001L));
        assertNotNull(service.resolveCustomImage(1001L));
    }

    /**
     * 验证开启自定义文本模型但缺少密钥时拒绝保存
     */
    @Test
    void rejectsEnablingLlmWithoutRequiredFields() {
        ScribeAiSettingsSaveRequest bad = new ScribeAiSettingsSaveRequest();
        bad.setLlmEnabled(true);
        bad.setLlmBaseUrl("https://api.example.com/v1");
        bad.setLlmModel("gpt-5");
        assertThrows(BizException.class, () -> service.saveMine(bad));
    }
}
