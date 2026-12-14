package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("notices")
public class Notice {

    @TableId
    private String id;
    private String text;
    private String time;
    private LocalDateTime createdAt;
}
