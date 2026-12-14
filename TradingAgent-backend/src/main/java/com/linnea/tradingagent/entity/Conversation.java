package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;
import java.util.List;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.linnea.tradingagent.dto.ChatMessage;

import lombok.Data;

@Data
@TableName("conversations")
public class Conversation {

    @TableId
    private String id;
    private String ownerId;
    private String peerId;
    private String productId;
    private Integer unread;
    private Integer peerUnread;
    private String time;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    @TableField(exist = false)
    private List<ChatMessage> messages;
}
