package com.linnea.tradingagent.dto;

import lombok.Data;

/** 从收藏、成交、求购、浏览价格分布推断出的预算带 */
@Data
public class ProfileBudget {

    private Integer min;
    private Integer max;
}
