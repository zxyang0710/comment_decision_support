package com.zxyang.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;

import com.zxyang.pojo.Comment;
import com.zxyang.pojo.CommentQueryParam;

/**
 * 评论表 Mapper
 */
@Mapper
public interface CommentMapper {

    /**
     * 按条件查询评论列表
     */
    List<Comment> list(CommentQueryParam param);

    /**
     * 新增单条评论
     */
    void insert(Comment comment);

    /**
     * 批量新增评论
     */
    void insertBatch(List<Comment> list);

    /**
     * 获取指定用户的评论最大点赞数
     */
    Integer getMaxLikeCount(@org.apache.ibatis.annotations.Param("userId") Integer userId);

    /**
     * 批量删除评论（仅限当前用户）
     */
    void deleteBatch(@org.apache.ibatis.annotations.Param("userId") Integer userId,
                     @org.apache.ibatis.annotations.Param("ids") List<Integer> ids);
}
