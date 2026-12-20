package com.linnea.tradingagent.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 广场帖子媒体项：图片或视频 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PostMedia {
    private String type;      // image | video
    private String url;
    private String thumbUrl;
    private Integer width;
    private Integer height;
    private Integer duration;  // 视频时长（秒）
}
