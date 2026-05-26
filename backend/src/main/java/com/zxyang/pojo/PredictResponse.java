package com.zxyang.pojo;

import java.util.ArrayList;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PredictResponse {
    private Integer emotionLabel;
    private Integer productLabel;
    private Integer serviceLabel;
    private List<KeywordSpan> keywords;

    public PredictResponse(Integer emotionLabel, Integer productLabel, Integer serviceLabel) {
        this.emotionLabel = emotionLabel;
        this.productLabel = productLabel;
        this.serviceLabel = serviceLabel;
        this.keywords = new ArrayList<>();
    }
}
