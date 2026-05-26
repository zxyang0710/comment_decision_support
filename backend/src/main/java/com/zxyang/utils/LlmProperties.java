package com.zxyang.utils;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.llm")
public class LlmProperties {

    private Provider local = new Provider();
    private Provider gpt = new Provider();
    private Insight insight = new Insight();
    private String localPredictUrl = "http://127.0.0.1:5000/predict";
    private Integer timeoutMs = 15000;

    @Data
    public static class Provider {
        private boolean enabled = false;
        private String baseUrl = "";
        private String embeddingUrl = "";
        private String apiKey = "";
        private String model = "";
        private String embeddingModel = "";
    }

    @Data
    public static class Insight {
        /**
         * local / gpt / auto
         */
        private String provider = "gpt";
        private boolean allowFallback = true;
    }
}
