package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;
import java.util.List;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.linnea.tradingagent.dto.ProfileBudget;
import com.linnea.tradingagent.dto.ProfileHypothesis;
import com.linnea.tradingagent.dto.ProfileInterest;
import com.linnea.tradingagent.dto.ProfileReasoningStep;

import lombok.Data;

/**
 * 画像 Agent 生成并沉淀的用户画像快照（带版本、推断假设与推理轨迹）。
 * 仅运营后台可见，不向用户展示推理过程。
 */
@Data
@TableName(value = "user_profiles", autoResultMap = true)
public class UserProfile {

    @TableId
    private String userId;
    private Integer version;
    private String summary;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> tags;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<ProfileInterest> interests;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private ProfileBudget budget;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<ProfileHypothesis> hypotheses;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<ProfileReasoningStep> reasoningTrace;
    private LocalDateTime lastActiveAt;
    private LocalDateTime lastReasonedAt;
    private String triggerSource;
    private LocalDateTime updatedAt;
}
