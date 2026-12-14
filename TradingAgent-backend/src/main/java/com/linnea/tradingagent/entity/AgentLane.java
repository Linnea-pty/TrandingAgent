package com.linnea.tradingagent.entity;

import java.util.List;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;

import lombok.Data;

@Data
@TableName(value = "agent_lanes", autoResultMap = true)
public class AgentLane {

    @TableId
    private String id;
    private String taskId;
    private String productId;
    private String sellerId;
    private String status;
    private Integer startPrice;
    private Integer target;
    private Integer price;
    private Integer rounds;
    private Integer maxRounds;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> health;
    private Integer sortOrder;
    @TableField(exist = false)
    private List<AgentLaneMessage> messages;
}
