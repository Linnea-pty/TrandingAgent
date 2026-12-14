package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;
import java.util.List;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.Data;

@Data
@TableName(value = "products", autoResultMap = true)
public class Product {

    @TableId
    private String id;
    private String title;
    @JsonProperty("desc")
    private String description;
    private Integer price;
    @TableField("original_price")
    private Integer original;
    private String category;
    @JsonProperty("condition")
    @TableField("item_condition")
    private String itemCondition;
    private String campus;
    private String sellerId;
    private LocalDateTime createdAt;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> tags;
    private Integer views;
    private Integer likes;
    private String status;
    private Integer seed;
    private String reviewReason;
    @TableField(exist = false)
    private List<ProductImage> images;
}
