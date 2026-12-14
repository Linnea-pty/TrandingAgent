package com.linnea.tradingagent.dto;

import java.util.List;

public record AnswerSubmitRequest(List<AnswerItem> answers) {

    public record AnswerItem(String questionId, String answer) {
    }
}
