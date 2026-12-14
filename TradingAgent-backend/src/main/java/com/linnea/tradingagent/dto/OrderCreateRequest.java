package com.linnea.tradingagent.dto;

public record OrderCreateRequest(String productId, String method, String location, String note) {
}
