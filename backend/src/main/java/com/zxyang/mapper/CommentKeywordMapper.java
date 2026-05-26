package com.zxyang.mapper;

import com.zxyang.pojo.CommentKeyword;
import com.zxyang.pojo.KeywordSpan;
import com.zxyang.pojo.KeywordStat;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface CommentKeywordMapper {

    void deleteByCommentId(@Param("commentId") Integer commentId);

    void insertBatch(@Param("list") List<CommentKeyword> list);

    List<CommentKeyword> listByCommentIds(@Param("commentIds") List<Integer> commentIds);

    List<CommentKeyword> listByCommentId(@Param("commentId") Integer commentId);

    List<KeywordStat> topKeywords(@Param("userId") Integer userId,
                                  @Param("keywordType") String keywordType,
                                  @Param("limit") Integer limit);
}
