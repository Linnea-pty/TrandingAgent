package com.linnea.tradingagent.dto;

import java.util.List;

import lombok.Data;

/** 画像 Agent 一次推理的终态输出 */
@Data
public class ProfileAgentOutput {

    private String summary;
    private List<String> tags;
    private List<ProfileInterest> interests;
    private ProfileBudget budget;
    private List<ProfileHypothesis> hypotheses;
    private List<ProfileCandidate> recommendations;
}
