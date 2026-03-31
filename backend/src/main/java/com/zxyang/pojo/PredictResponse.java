package com.zxyang.pojo;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class PredictResponse {
    private Integer emotionLabel;
    private Integer productLabel;
    private Integer serviceLabel;
}
