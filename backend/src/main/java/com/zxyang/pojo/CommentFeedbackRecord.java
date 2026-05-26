package com.zxyang.pojo;

import java.time.LocalDateTime;

import lombok.Data;

@Data
public class CommentFeedbackRecord {
    private Long id;
    private Integer commentId;
    private Integer userId;
    private Integer emotionLabel;
    private Integer productLabel;
    private Integer serviceLabel;
    private String keywordsJson;
    private String reason;
    private String status;
    private String batchId;
    private LocalDateTime createTime;
    private LocalDateTime learnedTime;

    // for join query
    private String content;
    private Integer commentEmotionLabel;
    private Integer commentProductLabel;
    private Integer commentServiceLabel;
}
