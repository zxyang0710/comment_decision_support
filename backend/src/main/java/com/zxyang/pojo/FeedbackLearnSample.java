package com.zxyang.pojo;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class FeedbackLearnSample {
    private String content;
    private Integer emotionLabel;
    private Integer productLabel;
    private Integer serviceLabel;
    private List<KeywordSpan> keywords;
}
