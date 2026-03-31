package com.zxyang.pojo;

import lombok.Data;

/**
 * 单条评论上传 DTO
 */
@Data
public class CommentUploadDTO {

    private Integer userId;

    private String content;

    private Integer emotionLabel;

    private Integer productLabel;

    private Integer serviceLabel;
}
