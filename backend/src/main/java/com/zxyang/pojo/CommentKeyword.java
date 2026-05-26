package com.zxyang.pojo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class CommentKeyword {
    private Long id;
    private Integer commentId;
    private String keywordText;
    private String keywordType;
    private Integer startOffset;
    private Integer endOffset;
    private LocalDateTime createTime;
}
