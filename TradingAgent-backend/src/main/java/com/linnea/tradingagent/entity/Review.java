package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;
import java.util.List;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;

import lombok.Data;

@Data
@TableName(value = "reviews", autoResultMap = true)
public class Review {

    @TableId
    private String id;
    private String fromId;
    private String toId;
    private String orderId;
    private Integer rating;
    private String text;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> tags;
    private LocalDateTime createdAt;
}
