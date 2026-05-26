package com.zxyang.pojo;

import java.util.ArrayList;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class TopicInsight {
    private String topic;
    private long count;
    private double ratio;
    private List<String> examples = new ArrayList<>();
}
