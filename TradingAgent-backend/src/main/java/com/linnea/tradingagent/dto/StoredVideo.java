package com.linnea.tradingagent.dto;

public record StoredVideo(
        String url,
        String objectKey,
        String mimeType,
        Long size
) {
}
