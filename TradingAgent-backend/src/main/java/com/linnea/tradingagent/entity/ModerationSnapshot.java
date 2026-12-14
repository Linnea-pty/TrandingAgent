package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("moderation_snapshots")
public class ModerationSnapshot {

    @TableId
    private String id;
    private String productId;
    private LocalDateTime capturedAt;
    private String payload;
}
