package com.zxyang.pojo;

import lombok.Data;

@Data
public class CommentFeedbackQueryParam {
    private Integer pageNum = 1;
    private Integer pageSize = 10;
    private Integer userId;
    private Integer commentId;
}
