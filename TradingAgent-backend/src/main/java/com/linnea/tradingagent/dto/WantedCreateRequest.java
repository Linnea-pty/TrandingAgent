package com.linnea.tradingagent.dto;

public record WantedCreateRequest(String title, Integer budget, String desc, String category, String deadline) {
}
