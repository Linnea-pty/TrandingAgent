package com.linnea.tradingagent.dto;

import java.util.List;

public record ProductRequest(
        String title,
        String desc,
        Integer price,
        Integer original,
        String category,
        String condition,
        String campus,
        List<String> tags,
        List<ImageInput> images
) {
}
