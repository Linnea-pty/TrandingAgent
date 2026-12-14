package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("reports")
public class Report {

    @TableId
    private String id;
    private String type;
    private String target;
    private String reason;
    private String reporterId;
    private String status;
    private LocalDateTime createdAt;
}
