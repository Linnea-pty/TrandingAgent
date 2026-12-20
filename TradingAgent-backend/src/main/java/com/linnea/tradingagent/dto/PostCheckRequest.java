package com.linnea.tradingagent.dto;

import java.util.List;

public record PostCheckRequest(
        String title,
        String body,
        String topic,
        List<PostMedia> media
) {
}
