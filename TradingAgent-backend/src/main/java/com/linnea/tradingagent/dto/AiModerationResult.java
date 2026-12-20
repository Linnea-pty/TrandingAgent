package com.linnea.tradingagent.dto;

import java.util.List;

import lombok.Data;

/** 审核 Agent 语义层的结构化输出：结论 + 证据 + 置信度 + 改写建议 */
@Data
public class AiModerationResult {

    private String verdict;
    private String summary;
    private List<Item> findings;

    @Data
    public static class Item {
        private String verdict;
        private String rule;
        private String message;
        private String fix;
        private String evidence;
        private Double confidence;
    }
}
