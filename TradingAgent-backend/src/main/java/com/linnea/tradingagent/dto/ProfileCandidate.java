package com.linnea.tradingagent.dto;

import lombok.Data;

/** Agent 给出的候选商品（仅内部批次与排查用，不在前台展示理由） */
@Data
public class ProfileCandidate {

    private String productId;
    private Double score;
    private String reason;
}
