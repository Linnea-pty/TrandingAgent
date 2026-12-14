package com.linnea.tradingagent.dto;

public record ImageInput(
        String objectKey,
        String thumbObjectKey,
        Integer width,
        Integer height
) {
}
