package com.zxyang.pojo;

import java.time.LocalDate;
import java.util.List;

import lombok.Data;

/**
 * Comment entity (table: comment)
 */
@Data
public class Comment {

    private Integer id;

    /** User ID of the publisher */
    private Integer userId;

    /** Comment content */
    private String content;

    /** Emotion label */
    private Integer emotionLabel;

    /** Product suggestion label */
    private Integer productLabel;

    /** Service suggestion label */
    private Integer serviceLabel;

    /** Like count */
    private Integer likeCount;

    /** Publish date */
    private LocalDate publishTime;

    /**
     * Parsed keyword spans for frontend highlighting.
     */
    private List<KeywordSpan> keywords;
}
