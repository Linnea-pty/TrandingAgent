package com.linnea.tradingagent.dto;

import lombok.Data;

/** 画像 Agent 推断出的需求假设：显性 / 关联 / 场景 */
@Data
public class ProfileHypothesis {

    private String need;
    private String type;
    private Double confidence;
    private String reason;
}
