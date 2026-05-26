package com.zxyang.mapper;

import com.zxyang.pojo.ModelRefreshTask;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;

@Mapper
public interface ModelRefreshTaskMapper {

    void insert(ModelRefreshTask task);

    void markRunning(@Param("id") Long id,
                     @Param("startTime") LocalDateTime startTime);

    void markSuccess(@Param("id") Long id,
                     @Param("totalComments") Integer totalComments,
                     @Param("successCount") Integer successCount,
                     @Param("finishTime") LocalDateTime finishTime);

    void markFailed(@Param("id") Long id,
                    @Param("totalComments") Integer totalComments,
                    @Param("successCount") Integer successCount,
                    @Param("failReason") String failReason,
                    @Param("finishTime") LocalDateTime finishTime);

    ModelRefreshTask findLatestSuccessGlobal();
}
