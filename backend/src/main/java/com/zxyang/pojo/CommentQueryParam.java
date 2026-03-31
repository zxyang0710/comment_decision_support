package com.zxyang.pojo;

import lombok.Data;

/**
 * 评论列表查询参数
 */
@Data
public class CommentQueryParam {

    /** 当前页码，从 1 开始 */
    private Integer pageNum = 1;

    /** 每页条数 */
    private Integer pageSize = 10;

    /** 当前登录用户 ID */
    private Integer userId;

    /** 情感标签筛选 */
    private Integer emotionLabel;

    /** 产品标签筛选 */
    private Integer productLabel;

    /** 服务标签筛选 */
    private Integer serviceLabel;

    /** 内容关键字搜索 */
    private String content;

    /** 点赞数最小值（可选） */
    private Integer likeCountMin;

    /** 点赞数最大值（可选） */
    private Integer likeCountMax;

    /** 发布时间起始（yyyy-MM-dd，可选） */
    private String publishDateStart;

    /** 发布时间结束（yyyy-MM-dd，可选） */
    private String publishDateEnd;

    /** 排序模式：value/product/service/emotion/likes/time */
    private String sortMode;

    /** 价值计算权重：情感 */
    private Double wEmotion;

    /** 价值计算权重：商品建议 */
    private Double wProduct;

    /** 价值计算权重：服务建议 */
    private Double wService;

    /** 价值计算权重：点赞认可 */
    private Double wLike;

    /** 价值计算权重：时间价值 */
    private Double wTime;

    /** 时效衰减常数 T（天） */
    private Double t;
}
