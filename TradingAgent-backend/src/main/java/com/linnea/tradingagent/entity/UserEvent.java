package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;
import java.util.Map;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;

import lombok.Data;

/**
 * 用户行为事件：浏览、搜索、点赞、收藏、评论、发帖、求购、下单、推荐曝光/点击/不感兴趣。
 * 画像 Agent 的全部推理都建立在真实事件证据之上。
 */
@Data
@TableName(value = "user_events", autoResultMap = true)
public class UserEvent {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String userId;
    private String eventType;
    private String targetType;
    private String targetId;
    private String targetTitle;
    private String content;
    private Integer dwellMs;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private Map<String, Object> metadata;
    private LocalDateTime createdAt;
}
