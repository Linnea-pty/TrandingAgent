package com.linnea.tradingagent.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Finding {
    private String id;
    private String verdict;
    private String scene;
    private String rule;
    private String target;
    private String message;
    private String fix;
}
