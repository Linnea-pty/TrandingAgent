package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.Data;

@Data
@TableName("wanted")
public class Wanted {

    @TableId
    private String id;
    private String title;
    private Integer budget;
    @JsonProperty("desc")
    private String description;
    private String userId;
    private LocalDateTime createdAt;
    private String category;
    private Integer replies;
    private String status;
    private String deadline;
}
