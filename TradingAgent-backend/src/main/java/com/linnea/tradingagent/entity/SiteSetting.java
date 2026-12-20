package com.linnea.tradingagent.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("site_settings")
public class SiteSetting {

    @TableId("setting_key")
    private String settingKey;
    private String settingValue;
}
