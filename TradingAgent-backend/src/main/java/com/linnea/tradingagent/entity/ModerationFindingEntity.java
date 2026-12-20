package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("moderation_findings")
public class ModerationFindingEntity {

    @TableId
    private String id;
    private String scene;
    private String verdict;
    private String ruleCode;
    private String target;
    private String message;
    private String fixText;
    private String taskId;
    private String conversationId;
    private String content;
    private String evidence;
    private Double confidence;
    private String source;
    private String feedback;
    private String feedbackBy;
    private LocalDateTime feedbackAt;
    private LocalDateTime createdAt;
}
