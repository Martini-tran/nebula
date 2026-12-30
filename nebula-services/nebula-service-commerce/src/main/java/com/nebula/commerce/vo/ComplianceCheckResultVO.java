package com.nebula.commerce.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComplianceCheckResultVO {

    private boolean passed;
    private String status;
    private int blockCount;
    private int warnCount;
    private List<Issue> issues;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Issue {
        private Long ruleId;
        private Integer shotSeq;
        private String pattern;
        private String severity;
        private String reason;
        private String safeAlternative;
    }
}
