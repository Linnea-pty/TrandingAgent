package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;
import java.util.List;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.linnea.tradingagent.dto.TimelineStep;

import lombok.Data;

@Data
@TableName(value = "orders", autoResultMap = true)
public class Order {

    @TableId
    private String id;
    private String productId;
    private String buyerId;
    private String sellerId;
    private Integer price;
    private String status;
    private LocalDateTime createdAt;
    private String method;
    private String location;
    private String note;
    private Boolean reviewed;
    private Boolean disputed;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<TimelineStep> timeline;
}
