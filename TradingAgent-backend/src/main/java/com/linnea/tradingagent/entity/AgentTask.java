package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;
import java.util.List;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.linnea.tradingagent.dto.ClarifyQuestion;
import com.linnea.tradingagent.dto.Finding;
import com.linnea.tradingagent.dto.HealthItem;
import com.linnea.tradingagent.dto.PickupStep;
import com.linnea.tradingagent.dto.Requirement;
import com.linnea.tradingagent.dto.TaskEvent;
import com.linnea.tradingagent.dto.WantedDraft;

import lombok.Data;

@Data
@TableName(value = "agent_tasks", autoResultMap = true)
public class AgentTask {

    @TableId
    private String id;
    private String userId;
    private String rawInput;
    private String title;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private String status;
    private Integer budget;
    private String deadline;
    private String category;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<Requirement> needs;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<ClarifyQuestion> questions;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<TaskEvent> events;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<PickupStep> pickup;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<HealthItem> health;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<Finding> moderation;
    private String recommendedLaneId;
    private String orderId;
    private Integer savings;
    private Integer progress;
    private Integer suggestedPrice;
    private Boolean suggestWanted;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private WantedDraft wantedDraft;
    @TableField(exist = false)
    private List<AgentLane> lanes;
}
