package com.zxyang.pojo;

import lombok.Data;

@Data
public class CommentStats {
    private Long totalCount;
    private Long positiveCount;
    private Long neutralCount;
    private Long negativeCount;
    private Long productSuggestCount;
    private Long serviceSuggestCount;
    private String lastModelRefreshTime;
}
