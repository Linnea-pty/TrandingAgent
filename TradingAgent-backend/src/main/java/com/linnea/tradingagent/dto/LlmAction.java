package com.linnea.tradingagent.dto;

import java.util.Map;

import lombok.Data;

/** 大模型在推理循环中输出的单步动作：thought + action + args */
@Data
public class LlmAction {

    private String thought;
    private String action;
    private Map<String, Object> args;
}
