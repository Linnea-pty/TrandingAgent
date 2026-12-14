package com.linnea.tradingagent.dto;

public record PasswordChangeRequest(String oldPassword, String newPassword) {
}
