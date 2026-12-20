package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("post_comments")
public class PostComment {

    @TableId
    private String id;
    private String postId;
    private String userId;
    private String body;
    private LocalDateTime createdAt;
}
