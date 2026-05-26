package com.zxyang.pojo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AdviceCacheRecord {
    private Long id;
    private Integer userId;
    private Integer topK;
    private String adviceJson;
    private String modelName;
    private String suggestionSource;
    private LocalDateTime updatedAt;
}
