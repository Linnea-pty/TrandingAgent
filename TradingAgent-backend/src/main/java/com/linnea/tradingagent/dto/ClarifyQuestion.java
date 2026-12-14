package com.linnea.tradingagent.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ClarifyQuestion {
    private String id;
    private String text;
    private List<String> options;
    private String answer;
}
