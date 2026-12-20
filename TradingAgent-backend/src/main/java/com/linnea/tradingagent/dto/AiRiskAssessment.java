package com.linnea.tradingagent.dto;

import java.util.List;

import lombok.Data;

/** 监控 Agent 的风险归因输出：标签 + 证据 + 建议 + 置信度 */
@Data
public class AiRiskAssessment {

    private String riskLabel;
    private String summary;
    private List<String> evidence;
    private String suggestion;
    private Double confidence;
}
