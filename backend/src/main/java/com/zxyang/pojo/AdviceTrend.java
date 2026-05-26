package com.zxyang.pojo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AdviceTrend {
    /**
     * up / down / flat
     */
    private String direction;
    private double last7dNegativeRatio;
    private double last30dNegativeRatio;
    private double delta;
    private long last7dSampleSize;
    private long last30dSampleSize;
}
