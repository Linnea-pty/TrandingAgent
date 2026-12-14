package com.linnea.tradingagent.dto;

public record StoredImage(
        String url,
        String thumbUrl,
        String objectKey,
        String thumbObjectKey,
        Integer width,
        Integer height
) {
}
