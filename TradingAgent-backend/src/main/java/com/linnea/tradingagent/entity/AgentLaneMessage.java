package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.Data;

@Data
@TableName("agent_lane_messages")
public class AgentLaneMessage {

    @TableId
    private String id;
    @JsonIgnore
    private String taskId;
    @JsonIgnore
    private String laneId;
    @JsonProperty("from")
    private String sender;
    private String text;
    private Integer price;
    @JsonProperty("at")
    @TableField("at_label")
    private String at;
    private String verdict;
    private String checkNote;
    @JsonIgnore
    private Integer sortOrder;
    @JsonIgnore
    private LocalDateTime createdAt;
}
