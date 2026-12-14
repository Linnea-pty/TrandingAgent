package com.linnea.tradingagent.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;

import lombok.Data;

@Data
@TableName("product_images")
public class ProductImage {

    @TableId(type = IdType.AUTO)
    @JsonIgnore
    private Long id;
    @JsonIgnore
    private String productId;
    private String objectKey;
    private String thumbObjectKey;
    private String url;
    private String thumbUrl;
    private Integer width;
    private Integer height;
    @JsonIgnore
    private Integer sortOrder;
    @JsonIgnore
    private LocalDateTime createdAt;
}
