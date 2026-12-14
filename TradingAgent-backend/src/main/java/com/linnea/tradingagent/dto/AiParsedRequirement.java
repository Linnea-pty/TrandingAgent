package com.linnea.tradingagent.dto;

import java.util.List;

import lombok.Data;

@Data
public class AiParsedRequirement {
    private Integer budget;
    private String category;
    private String itemName;
    private String deadline;
    private List<Requirement> needs;
    private List<ClarifyQuestion> questions;
}
