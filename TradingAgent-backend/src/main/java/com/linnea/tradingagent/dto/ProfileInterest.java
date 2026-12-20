package com.linnea.tradingagent.dto;

import lombok.Data;

/** 画像兴趣偏好：主题 + 权重 + 行为证据 */
@Data
public class ProfileInterest {

    private String name;
    private Double weight;
    private String evidence;
}
