package com.linnea.tradingagent.dto;

import java.util.List;

public record PublishCheckRequest(
        String title,
        String desc,
        String condition,
        String category,
        Integer price,
        List<ImageInfo> images
) {
    public record ImageInfo(String url, Integer width, Integer height, String hash) {
    }
}
