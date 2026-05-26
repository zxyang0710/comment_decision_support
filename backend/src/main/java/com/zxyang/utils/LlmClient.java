package com.zxyang.utils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zxyang.pojo.RiskTopic;
import com.zxyang.pojo.TopicInsight;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Component
public class LlmClient {

    private final LlmProperties properties;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    public LlmClient(LlmProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        int timeout = properties.getTimeoutMs() == null ? 15000 : properties.getTimeoutMs();
        factory.setConnectTimeout(timeout);
        factory.setReadTimeout(timeout);

        this.restTemplate = new RestTemplate(factory);
        this.restTemplate.getMessageConverters().removeIf(c -> c instanceof StringHttpMessageConverter);
        this.restTemplate.getMessageConverters().add(0, new StringHttpMessageConverter(StandardCharsets.UTF_8));
    }

    public AdviceResult generateInsightAdvice(double negativeRatio,
                                              List<RiskTopic> topTopics,
                                              List<TopicInsight> topicInsights,
                                              long totalComments) {
        String configuredProvider = normalizeProviderName(properties.getInsight().getProvider());
        boolean allowFallback = properties.getInsight().isAllowFallback();

        if ("local".equals(configuredProvider)) {
            AdviceResult localResult = generateAdviceWithProvider("local", negativeRatio, topTopics, topicInsights, totalComments);
            return localResult != null || !allowFallback
                    ? localResult
                    : generateAdviceWithProvider("gpt", negativeRatio, topTopics, topicInsights, totalComments);
        }

        if ("gpt".equals(configuredProvider)) {
            AdviceResult gptResult = generateAdviceWithProvider("gpt", negativeRatio, topTopics, topicInsights, totalComments);
            return gptResult != null || !allowFallback
                    ? gptResult
                    : generateAdviceWithProvider("local", negativeRatio, topTopics, topicInsights, totalComments);
        }

        AdviceResult preferredLocal = generateAdviceWithProvider("local", negativeRatio, topTopics, topicInsights, totalComments);
        if (preferredLocal != null) {
            return preferredLocal;
        }
        return generateAdviceWithProvider("gpt", negativeRatio, topTopics, topicInsights, totalComments);
    }

    private AdviceResult generateAdviceWithProvider(String providerName,
                                                    double negativeRatio,
                                                    List<RiskTopic> topTopics,
                                                    List<TopicInsight> topicInsights,
                                                    long totalComments) {
        LlmProperties.Provider provider = resolveProvider(providerName);
        if (!isProviderEnabled(provider)) {
            return null;
        }
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setAccept(List.of(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM));
            headers.setAcceptCharset(List.of(StandardCharsets.UTF_8));
            if (provider.getApiKey() != null && !provider.getApiKey().isBlank()) {
                headers.setBearerAuth(provider.getApiKey());
            }

            Map<String, Object> body = new HashMap<>();
            body.put("model", provider.getModel());
            body.put("temperature", 0.3);
            body.put("stream", false);

            String topicText = formatTopics(topTopics);
            String evidenceText = formatTopicEvidence(topicInsights);
            String prompt = buildAdvicePrompt(totalComments, negativeRatio, topicText, evidenceText);

            List<Map<String, String>> messages = new ArrayList<>();
            messages.add(Map.of(
                    "role", "system",
                    "content", "Answer in Chinese. Keep suggestions concise and actionable."));
            messages.add(Map.of("role", "user", "content", prompt));
            body.put("messages", messages);

            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
            String rawResponse = restTemplate.postForObject(provider.getBaseUrl(), entity, String.class);

            String content = normalizePossibleMojibake(extractAssistantContent(rawResponse));
            if (content == null || content.isBlank()) {
                return null;
            }

            List<String> suggestions = parseNumberedSuggestions(content);
            if (suggestions == null || suggestions.isEmpty()) {
                return null;
            }
            return new AdviceResult(suggestions, providerName, provider.getModel());
        } catch (Exception e) {
            log.warn("LLM generate advice failed. provider={}, err={}", providerName, e.getMessage());
            return null;
        }
    }

    private String buildAdvicePrompt(long totalComments,
                                     double negativeRatio,
                                     String topicText,
                                     String evidenceText) {
        return """
                You are a customer feedback analyst for food-delivery comments.
                Return exactly 3 actionable suggestions in Chinese.

                Context:
                - total_comments: %d
                - negative_ratio: %.4f
                - top_risk_topics: %s
                - topic_evidence:
                %s

                Rules:
                - Use the provided evidence comments as primary signals.
                - Do not invent topics that are not in the context.
                - Each line must be practical and directly executable.

                Strict output format (exactly 3 lines):
                1. ...
                2. ...
                3. ...
                """.formatted(totalComments, negativeRatio, topicText, evidenceText);
    }

    private String normalizeProviderName(String provider) {
        if (provider == null || provider.isBlank()) {
            return "auto";
        }
        String normalized = provider.trim().toLowerCase(Locale.ROOT);
        if ("llm".equals(normalized) || "openai".equals(normalized)) {
            return "gpt";
        }
        if (!"local".equals(normalized) && !"gpt".equals(normalized) && !"auto".equals(normalized)) {
            return "auto";
        }
        return normalized;
    }

    private LlmProperties.Provider resolveProvider(String providerName) {
        return "gpt".equalsIgnoreCase(providerName) ? properties.getGpt() : properties.getLocal();
    }

    private boolean isProviderEnabled(LlmProperties.Provider provider) {
        if (provider == null || !provider.isEnabled()) {
            return false;
        }
        if (provider.getBaseUrl() == null || provider.getBaseUrl().isBlank()) {
            return false;
        }
        return provider.getModel() != null && !provider.getModel().isBlank();
    }

    private String formatTopics(List<RiskTopic> topTopics) {
        if (topTopics == null || topTopics.isEmpty()) {
            return "none";
        }
        return topTopics.stream()
                .map(t -> "%s(count=%d, ratio=%.2f%%)".formatted(
                        t.getTopic(),
                        t.getCount(),
                        t.getRatio() * 100))
                .collect(Collectors.joining("; "));
    }

    private String formatTopicEvidence(List<TopicInsight> topicInsights) {
        if (topicInsights == null || topicInsights.isEmpty()) {
            return "- none";
        }
        StringBuilder sb = new StringBuilder();
        int topicLimit = Math.min(5, topicInsights.size());
        for (int i = 0; i < topicLimit; i++) {
            TopicInsight item = topicInsights.get(i);
            if (item == null) {
                continue;
            }
            sb.append("- topic: ")
                    .append(safeText(item.getTopic()))
                    .append(" (count=")
                    .append(item.getCount())
                    .append(", ratio=")
                    .append(String.format("%.2f%%", item.getRatio() * 100))
                    .append(")\n");

            List<String> examples = item.getExamples() == null ? List.of() : item.getExamples();
            int sampleLimit = Math.min(2, examples.size());
            for (int j = 0; j < sampleLimit; j++) {
                sb.append("  example")
                        .append(j + 1)
                        .append(": ")
                        .append(shortText(safeText(examples.get(j)), 120))
                        .append("\n");
            }
        }
        String out = sb.toString().trim();
        return out.isEmpty() ? "- none" : out;
    }

    private String safeText(String text) {
        return text == null ? "" : normalizePossibleMojibake(text).replace("\n", " ").trim();
    }

    private String shortText(String text, int maxLen) {
        if (text == null) {
            return "";
        }
        if (text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, maxLen) + "...";
    }

    private String extractAssistantContent(String rawResponse) {
        if (rawResponse == null || rawResponse.isBlank()) {
            return null;
        }

        try {
            JsonNode root = objectMapper.readTree(rawResponse);
            String direct = extractContentFromChoiceNode(root.path("choices"));
            if (direct != null && !direct.isBlank()) {
                return direct;
            }
        } catch (Exception ignore) {
            // Fallback to SSE parse.
        }

        StringBuilder assembled = new StringBuilder();
        String[] lines = rawResponse.replace("\r", "\n").split("\n");
        for (String line : lines) {
            String trimmed = line == null ? "" : line.trim();
            if (!trimmed.startsWith("data:")) {
                continue;
            }
            String payload = trimmed.substring(5).trim();
            if (payload.isEmpty() || "[DONE]".equals(payload)) {
                continue;
            }
            try {
                JsonNode node = objectMapper.readTree(payload);
                JsonNode choices = node.path("choices");
                if (!choices.isArray() || choices.isEmpty()) {
                    continue;
                }
                JsonNode first = choices.get(0);
                String whole = first.path("message").path("content").asText(null);
                if (whole != null && !whole.isBlank()) {
                    if (assembled.length() == 0) {
                        assembled.append(whole);
                    }
                    continue;
                }
                String delta = first.path("delta").path("content").asText(null);
                if (delta != null && !delta.isBlank()) {
                    assembled.append(delta);
                }
            } catch (Exception ignore) {
                // Skip malformed chunk.
            }
        }
        String merged = assembled.toString().trim();
        return merged.isEmpty() ? null : merged;
    }

    private String extractContentFromChoiceNode(JsonNode choices) {
        if (choices == null || !choices.isArray() || choices.isEmpty()) {
            return null;
        }
        JsonNode first = choices.get(0);
        String messageContent = first.path("message").path("content").asText(null);
        if (messageContent != null && !messageContent.isBlank()) {
            return messageContent;
        }
        String deltaContent = first.path("delta").path("content").asText(null);
        if (deltaContent != null && !deltaContent.isBlank()) {
            return deltaContent;
        }
        return null;
    }

    private List<String> parseNumberedSuggestions(String content) {
        List<String> result = new ArrayList<>();
        if (content == null || content.isBlank()) {
            return result;
        }
        String[] lines = content.replace("\r", "\n").split("\n");
        for (String rawLine : lines) {
            String line = rawLine == null ? "" : rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }
            line = line.replaceFirst("^[0-9]+[\\)\\.、\\s]+", "").trim();
            line = normalizePossibleMojibake(line);
            if (!line.isEmpty()) {
                result.add(line);
            }
            if (result.size() >= 3) {
                break;
            }
        }
        if (result.isEmpty()) {
            result.add(normalizePossibleMojibake(content.trim()));
        }
        return result;
    }

    private String normalizePossibleMojibake(String text) {
        if (text == null || text.isBlank()) {
            return text;
        }
        String best = text;
        int bestScore = scoreTextQuality(text);

        String isoCandidate = recode(text, StandardCharsets.ISO_8859_1, StandardCharsets.UTF_8);
        int isoScore = scoreTextQuality(isoCandidate);
        if (isoScore > bestScore) {
            best = isoCandidate;
            bestScore = isoScore;
        }

        String cp1252Candidate = recode(text, Charset.forName("windows-1252"), StandardCharsets.UTF_8);
        int cp1252Score = scoreTextQuality(cp1252Candidate);
        if (cp1252Score > bestScore) {
            best = cp1252Candidate;
        }

        return best;
    }

    private String recode(String text, Charset source, Charset target) {
        try {
            return new String(text.getBytes(source), target);
        } catch (Exception ignore) {
            return text;
        }
    }

    private int scoreTextQuality(String text) {
        if (text == null || text.isBlank()) {
            return Integer.MIN_VALUE / 4;
        }
        int cjk = 0;
        int badMarker = 0;
        int weirdLatin = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if ((ch >= '\u4e00' && ch <= '\u9fff') || (ch >= '\u3400' && ch <= '\u4dbf')) {
                cjk++;
            }
            if (ch == '脙' || ch == '脗' || ch == '芒' || ch == '锟') {
                badMarker++;
            }
            if (ch >= 0x00C0 && ch <= 0x017F) {
                weirdLatin++;
            }
        }
        return cjk * 3 - badMarker * 6 - weirdLatin;
    }

    @Data
    @AllArgsConstructor
    public static class AdviceResult {
        private List<String> suggestions;
        private String provider;
        private String modelName;
    }
}
