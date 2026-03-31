package com.zxyang.pojo;

import java.time.LocalDate;

import lombok.Data;

/**
 * 评论实体
 * 对应表：comment
 */
@Data
public class Comment {

    private Integer id;

    /** 发表该评论的用户 ID */
    private Integer userId;

    /** 评论内容 */
    private String content;

    /** 情感标签 */
    private Integer emotionLabel;

    /** 产品标签 */
    private Integer productLabel;

    /** 服务标签 */
    private Integer serviceLabel;

    /** 点赞数 */
    private Integer likeCount;

    /** 发布时间 */
    private LocalDate publishTime;
}
