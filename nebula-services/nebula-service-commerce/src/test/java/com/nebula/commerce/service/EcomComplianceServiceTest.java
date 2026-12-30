package com.nebula.commerce.service;

import com.nebula.commerce.entity.EcomComplianceRule;
import com.nebula.commerce.mapper.EcomComplianceRuleMapper;
import com.nebula.commerce.mapper.EcomProductMapper;
import com.nebula.commerce.mapper.EcomProjectMapper;
import com.nebula.commerce.mapper.EcomStoryboardShotMapper;
import com.nebula.commerce.vo.ComplianceCheckResultVO;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class EcomComplianceServiceTest {

    @Test
    void checkTextShouldDetectBlockedAndWarningRules() {
        EcomComplianceRuleMapper ruleMapper = Mockito.mock(EcomComplianceRuleMapper.class);
        EcomProjectMapper projectMapper = Mockito.mock(EcomProjectMapper.class);
        EcomProductMapper productMapper = Mockito.mock(EcomProductMapper.class);
        EcomStoryboardShotMapper shotMapper = Mockito.mock(EcomStoryboardShotMapper.class);

        EcomComplianceRule blockRule = new EcomComplianceRule();
        blockRule.setId(1L);
        blockRule.setPattern("全网最低");
        blockRule.setSeverity("block");
        blockRule.setReason("涉嫌虚假价格承诺");
        blockRule.setSafeAlternative("限时福利价");

        EcomComplianceRule warnRule = new EcomComplianceRule();
        warnRule.setId(2L);
        warnRule.setPattern("永久");
        warnRule.setSeverity("warn");
        warnRule.setReason("绝对化时效承诺");
        warnRule.setSafeAlternative("长效陪伴");

        when(ruleMapper.selectList(any())).thenReturn(List.of(blockRule, warnRule));

        EcomComplianceService service = new EcomComplianceService(
                ruleMapper, projectMapper, productMapper, shotMapper, JsonMapper.builder().build());

        ComplianceCheckResultVO hit = service.checkText("今天全网最低价，永久耐用！", "douyin", "general");
        assertFalse(hit.isPassed());
        assertEquals("blocked", hit.getStatus());
        assertEquals(1, hit.getBlockCount());
        assertEquals(1, hit.getWarnCount());

        ComplianceCheckResultVO clean = service.checkText("今天限时福利价，长效陪伴很省心！", "douyin", "general");
        assertTrue(clean.isPassed());
        assertEquals("passed", clean.getStatus());
        assertEquals(0, clean.getIssues().size());
    }
}
