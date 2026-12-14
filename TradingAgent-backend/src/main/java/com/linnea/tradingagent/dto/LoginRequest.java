package com.linnea.tradingagent.dto;

public record LoginRequest(String account, String password, String identity, String name) {
}
