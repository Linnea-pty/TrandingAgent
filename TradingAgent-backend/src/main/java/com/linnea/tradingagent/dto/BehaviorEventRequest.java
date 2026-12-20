package com.linnea.tradingagent.dto;

import java.util.Map;

import lombok.Data;

/** 前端批量上报的页面级行为（搜索词、停留时长、推荐曝光/点击/不感兴趣） */
@Data
public class BehaviorEventRequest {

    private String type;
    private String targetType;
    private String targetId;
    private String content;
    private Integer dwellMs;
    private Map<String, Object> metadata;
}
