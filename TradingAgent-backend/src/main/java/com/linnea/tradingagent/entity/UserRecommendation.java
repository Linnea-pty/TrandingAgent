package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** 画像 Agent 产出的推荐批次条目（reason 仅后台与排查使用） */
@Data
@TableName("user_recommendations")
public class UserRecommendation {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String userId;
    private String batchId;
    private String productId;
    private Integer rankOrder;
    private Double score;
    private String reason;
    private LocalDateTime generatedAt;
}
