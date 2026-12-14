package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("messages")
public class MessageEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String conversationId;
    private String sender;
    private String text;
    private String time;
    private String cardProductId;
    private Boolean image;
    private LocalDateTime createdAt;
}
