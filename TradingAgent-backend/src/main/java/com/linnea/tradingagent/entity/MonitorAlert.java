package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;
import java.util.List;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;

import lombok.Data;

/**
 * 监控 Agent 写入的结构化风险观察。只记录状态、证据与建议，不触发任何对话。
 */
@Data
@TableName(value = "monitor_alerts", autoResultMap = true)
public class MonitorAlert {

    @TableId
    private String id;
    private String alertType;
    private String riskLabel;
    private String targetType;
    private String targetId;
    private String userId;
    private String title;
    private String summary;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> evidence;
    private String suggestion;
    private Double confidence;
    private String status;
    private String disposition;
    private String handledBy;
    private LocalDateTime handledAt;
    private LocalDateTime createdAt;
}
