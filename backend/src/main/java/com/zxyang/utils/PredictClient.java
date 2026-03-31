package com.zxyang.utils;

import java.util.HashMap;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

@Component
public class PredictClient {

    private final RestTemplate restTemplate = new RestTemplate();
    private final String PREDICT_URL = "http://localhost:5000/predict";

    private Integer toInt(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(v));
        } catch (Exception e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    public Map<String, Integer> predict(String content) {
        try {
            Map<String, String> request = new HashMap<>();
            request.put("content", content);

            Map<String, Object> response = restTemplate.postForObject(PREDICT_URL, request, Map.class);
            if (response == null) {
                return null;
            }

            Map<String, Integer> result = new HashMap<>();
            result.put("emotionLabel", toInt(response.get("emotion_label")));
            result.put("productLabel", toInt(response.get("product_label")));
            result.put("serviceLabel", toInt(response.get("service_label")));
            return result;
        } catch (Exception e) {
            System.err.println("预测服务调用失败: " + e.getMessage());
            return null;
        }
    }
}
