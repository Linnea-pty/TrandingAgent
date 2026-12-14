package com.linnea.tradingagent.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChatMessage {
    @JsonProperty("from")
    private String from;
    private String text;
    private String time;
    private String cardProductId;
    private Boolean image;
}
