package com.zxyang.pojo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ModelRefreshTask {
    private Long id;
    private Integer userId;
    private String batchId;
    private String triggerSource;
    private String refreshMode;
    private String status;
    private Integer totalComments;
    private Integer successCount;
    private String failReason;
    private LocalDateTime createTime;
    private LocalDateTime startTime;
    private LocalDateTime finishTime;
}
