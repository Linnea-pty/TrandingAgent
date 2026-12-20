package com.linnea.tradingagent.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.Data;

@Data
@TableName("banners")
public class Banner {

    @TableId
    private String id;
    private String title;
    private String sub;
    private String tone;
    private String imageUrl;
    @JsonProperty("on")
    @TableField("on_air")
    private Boolean active;
    private Integer sortOrder;
}
