package com.linnea.tradingagent.dto;

import lombok.Data;

/** Agent 根据未找到商品的任务起草的求购草稿，供用户确认后发布 */
@Data
public class WantedDraft {
    private String title;
    private Integer budget;
    private String desc;
    private String category;
    private String deadline;
}
