package com.linnea.tradingagent.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PickupStep {
    private String id;
    private String label;
    private String detail;
    private int minutes;
    private String state;
}
