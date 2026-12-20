package com.linnea.tradingagent.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;

import lombok.Data;

@Data
@TableName("users")
public class User {

    @TableId
    private String id;
    private String account;
    private String phone;
    private String email;
    @JsonIgnore
    private String password;
    private String name;
    private String college;
    private String grade;
    private Integer credit;
    private Boolean verified;
    private String color;
    private String avatarUrl;
    @JsonIgnore
    private String avatarKey;
    private String bio;
    private String joined;
    private Integer sold;
    private BigDecimal rating;
    private Boolean banned;
    /** 账号角色：admin / buyer / seller / user */
    private String role;
    @JsonIgnore
    private LocalDateTime createdAt;
}
