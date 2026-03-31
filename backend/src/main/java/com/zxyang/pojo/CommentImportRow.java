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

    @ExcelProperty("emotion_label")
    private Integer emotionLabel;

    @ExcelProperty("product_label")
    private Integer productLabel;

    @ExcelProperty("service_label")
    private Integer serviceLabel;

    @ExcelProperty("like_count")
    private Integer likeCount;

    @ExcelProperty("publish_time")
    private String publishTime;
}
