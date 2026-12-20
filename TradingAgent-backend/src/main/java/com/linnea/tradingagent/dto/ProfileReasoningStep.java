package com.linnea.tradingagent.dto;

import java.util.Map;

import lombok.Data;

/** Agent 单步推理轨迹：思考 → 动作 → 观测（仅落库与后台排查使用） */
@Data
public class ProfileReasoningStep {

    private Integer step;
    private String thought;
    private String action;
    private Map<String, Object> args;
    private String observation;

    public ProfileReasoningStep() {
    }

    public ProfileReasoningStep(Integer step, String thought, String action, Map<String, Object> args, String observation) {
        this.step = step;
        this.thought = thought;
        this.action = action;
        this.args = args;
        this.observation = observation;
    }
}
