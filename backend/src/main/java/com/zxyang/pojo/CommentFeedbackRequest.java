package com.zxyang.pojo;

import java.util.List;

import lombok.Data;

@Data
public class CommentFeedbackRequest {
    private Integer commentId;
    private Integer emotionLabel;
    private Integer productLabel;
    private Integer serviceLabel;
    private List<KeywordSpan> keywords;
    private String reason;
}
