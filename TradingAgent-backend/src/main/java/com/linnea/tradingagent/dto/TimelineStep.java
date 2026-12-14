package com.linnea.tradingagent.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class TimelineStep {
    private String label;
    private String time;
    private boolean done;
}
