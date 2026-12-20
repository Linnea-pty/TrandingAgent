package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;
import java.util.List;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.linnea.tradingagent.dto.PostMedia;

import lombok.Data;

@Data
@TableName(value = "posts", autoResultMap = true)
public class Post {

    @TableId
    private String id;
    private String title;
    private String body;
    private String userId;
    private LocalDateTime createdAt;
    private Integer likes;
    private Integer comments;
    private String topic;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<PostMedia> media;
    private String monitorStatus;
    private String monitorNote;
}
