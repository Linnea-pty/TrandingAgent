package com.linnea.tradingagent.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.linnea.tradingagent.entity.AgentLaneMessage;

/** 卖家视角的单路议价：只暴露自己商品这一条线，不含买家预算与其他候选 */
public record SellerNegotiation(
        String laneId,
        String taskId,
        String productId,
        String buyerId,
        String taskTitle,
        String status,
        int startPrice,
        int price,
        int rounds,
        int maxRounds,
        List<AgentLaneMessage> messages,
        LocalDateTime updatedAt) {
}
