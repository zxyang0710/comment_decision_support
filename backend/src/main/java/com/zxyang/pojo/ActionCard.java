package com.zxyang.pojo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ActionCard {
    /**
     * P1 / P2 / P3
     */
    private String priority;
    private String action;
    private String expectedImpact;
    private String ownerRole;
}
