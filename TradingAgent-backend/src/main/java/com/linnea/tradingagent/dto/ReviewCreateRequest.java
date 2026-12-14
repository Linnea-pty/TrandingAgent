package com.linnea.tradingagent.dto;

import java.util.List;

public record ReviewCreateRequest(String orderId, Integer rating, String text, List<String> tags, Boolean anonymous) {
}
