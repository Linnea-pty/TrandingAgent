package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("posts")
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
}
