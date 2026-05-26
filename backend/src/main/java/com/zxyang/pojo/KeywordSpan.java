package com.zxyang.pojo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class KeywordSpan {
    private String text;
    private Integer start;
    private Integer end;
    private String type; // PRODUCT / SERVICE
}

