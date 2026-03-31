package com.zxyang.service;

import org.springframework.web.multipart.MultipartFile;
import com.zxyang.pojo.Comment;
import com.zxyang.pojo.CommentQueryParam;
import com.zxyang.pojo.PageResult;
import java.util.List;

/**
 * 评论相关业务
 */
public interface CommentService {

    /**
     * 分页查询当前用户的评论列表
     */
    PageResult<Comment> page(CommentQueryParam param);

    /**
     * 新增单条评论
     */
    void create(Comment comment);

    /**
     * 批量导入评论（直接入库）
     */
    void insertBatch(List<Comment> list);

    /**
     * 仅预测文件内容，不入库（用于预览）
     */
    List<Comment> predictFile(MultipartFile file, Integer userId) throws Exception;

    /**
     * 按价值排序查询当前用户的评论列表
     */
    PageResult<Comment> listByValue(CommentQueryParam param);
}
