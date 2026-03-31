package com.zxyang.pojo;

import java.util.List;

import lombok.Data;

@Data
public class CommentBatchUploadDTO {

    private Integer userId;

    private List<Comment> rows;
}
