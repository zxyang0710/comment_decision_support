package com.zxyang.pojo;

import com.alibaba.excel.annotation.ExcelProperty;

import lombok.Data;

/**
 * 评论导入行（用于 Excel/CSV）
 * 列名需匹配：content, emotion_label, product_label, service_label, like_count,
 * publish_time
 */
@Data
public class CommentImportRow {

    @ExcelProperty("content")
    private String content;

    /** Support train dataset header name */
    @ExcelProperty("text")
    private String text;

    /** Common alias in some files */
    @ExcelProperty("comment")
    private String comment;

    /** Common alias in some files */
    @ExcelProperty("commentContent")
    private String commentContent;

    /** Chinese alias */
    @ExcelProperty("评论内容")
    private String contentZh;

    @ExcelProperty("emotion_label")
    private Integer emotionLabel;

    /** Camel case alias */
    @ExcelProperty("emotionLabel")
    private Integer emotionLabelCamel;

    @ExcelProperty("product_label")
    private Integer productLabel;

    /** Camel case alias */
    @ExcelProperty("productLabel")
    private Integer productLabelCamel;

    @ExcelProperty("service_label")
    private Integer serviceLabel;

    /** Camel case alias */
    @ExcelProperty("serviceLabel")
    private Integer serviceLabelCamel;

    @ExcelProperty("like_count")
    private Integer likeCount;

    /** Camel case alias */
    @ExcelProperty("likeCount")
    private Integer likeCountCamel;

    @ExcelProperty("publish_time")
    private String publishTime;

    /** Camel case alias */
    @ExcelProperty("publishTime")
    private String publishTimeCamel;

    /** Chinese alias */
    @ExcelProperty("发布时间")
    private String publishTimeZh;
}
