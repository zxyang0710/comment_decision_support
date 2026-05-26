package com.zxyang.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;

import com.zxyang.pojo.AdviceCacheRecord;
import com.zxyang.pojo.Comment;
import com.zxyang.pojo.CommentFeedbackQueryParam;
import com.zxyang.pojo.CommentFeedbackRecord;
import com.zxyang.pojo.CommentQueryParam;
import com.zxyang.pojo.CommentStats;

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

    /**
     * 当前用户首页统计
     */
    CommentStats statsByUserId(@org.apache.ibatis.annotations.Param("userId") Integer userId);

    /**
     * Query all comments by user for account-level aggregation.
     */
    String findLatestLearnedTime();

    List<Comment> listByUserId(@org.apache.ibatis.annotations.Param("userId") Integer userId);

    List<Comment> listAllComments();

    Comment getByIdAndUserId(@org.apache.ibatis.annotations.Param("id") Integer id,
                             @org.apache.ibatis.annotations.Param("userId") Integer userId);

    void updateLabelsById(Comment comment);

    void insertFeedback(CommentFeedbackRecord feedback);

    List<CommentFeedbackRecord> listFeedbackByUser(CommentFeedbackQueryParam param);

    List<CommentFeedbackRecord> listPendingFeedbackWithComment(@org.apache.ibatis.annotations.Param("userId") Integer userId);

    List<CommentFeedbackRecord> listLearnedFeedbackWithComment();

    Integer countPendingFeedback(@org.apache.ibatis.annotations.Param("userId") Integer userId);

    void markFeedbackLearned(@org.apache.ibatis.annotations.Param("ids") List<Long> ids,
                             @org.apache.ibatis.annotations.Param("batchId") String batchId);

    Integer countMissingKeywords(@org.apache.ibatis.annotations.Param("userId") Integer userId);

    List<Comment> listMissingKeywords(@org.apache.ibatis.annotations.Param("userId") Integer userId,
                                      @org.apache.ibatis.annotations.Param("limit") Integer limit);

    AdviceCacheRecord getAdviceCache(@org.apache.ibatis.annotations.Param("userId") Integer userId,
                                     @org.apache.ibatis.annotations.Param("topK") Integer topK);

    void upsertAdviceCache(@org.apache.ibatis.annotations.Param("userId") Integer userId,
                           @org.apache.ibatis.annotations.Param("topK") Integer topK,
                           @org.apache.ibatis.annotations.Param("adviceJson") String adviceJson,
                           @org.apache.ibatis.annotations.Param("modelName") String modelName,
                           @org.apache.ibatis.annotations.Param("suggestionSource") String suggestionSource);

    void deleteAdviceCacheByUserId(@org.apache.ibatis.annotations.Param("userId") Integer userId);

    void deleteAllAdviceCache();
}
