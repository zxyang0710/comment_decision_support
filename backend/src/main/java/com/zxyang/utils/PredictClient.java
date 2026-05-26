package com.zxyang.utils;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zxyang.mapper.CommentMapper;
import com.zxyang.pojo.CommentFeedbackRecord;
import com.zxyang.pojo.FeedbackLearnSample;
import com.zxyang.pojo.KeywordSpan;
import com.zxyang.pojo.PredictResponse;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class PredictClient {

    private static final int FEEDBACK_K = 3;
    private static final double FEEDBACK_SIM_THRESHOLD = 0.88D;

    private final LlmProperties properties;
    private final ObjectMapper objectMapper;
    private final RestTemplate restTemplate;
    private final CommentMapper commentMapper;

    public PredictClient(LlmProperties properties, ObjectMapper objectMapper, CommentMapper commentMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.commentMapper = commentMapper;

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        int timeout = properties.getTimeoutMs() == null ? 60000 : properties.getTimeoutMs();
        factory.setConnectTimeout(Math.min(timeout, 15000));
        factory.setReadTimeout(timeout);

        this.restTemplate = new RestTemplate(factory);
        this.restTemplate.getMessageConverters().removeIf(c -> c instanceof StringHttpMessageConverter);
        this.restTemplate.getMessageConverters().add(0, new StringHttpMessageConverter(StandardCharsets.UTF_8));
    }

    public PredictResponse predictWithKeywords(String content) {
        try {
            if (content == null || content.isBlank()) {
                return null;
            }
            PredictResponse base = predictByGpt(content);
            if (base == null) {
                base = predictByLocalModel(content);
            }
            return applyFeedbackOverride(content, base);
        } catch (Exception ignore) {
            return applyFeedbackOverride(content, predictByLocalModel(content));
        }
    }

    public List<PredictResponse> predictBatchWithKeywords(List<String> contents) {
        List<PredictResponse> result = new ArrayList<>();
        if (contents == null || contents.isEmpty()) {
            return result;
        }
        for (String content : contents) {
            result.add(predictWithKeywords(content));
        }
        return result;
    }

    public Map<String, Integer> predict(String content) {
        PredictResponse response = predictWithKeywords(content);
        if (response == null) {
            return null;
        }
        Map<String, Integer> result = new HashMap<>();
        result.put("emotionLabel", response.getEmotionLabel());
        result.put("productLabel", response.getProductLabel());
        result.put("serviceLabel", response.getServiceLabel());
        return result;
    }

    public Map<String, Object> learnFromFeedback(List<FeedbackLearnSample> samples, String batchId) {
        Map<String, Object> result = new HashMap<>();
        result.put("status", "learned");
        result.put("mode", "gpt_feedback_memory");
        result.put("batchId", batchId);
        result.put("sampleCount", samples == null ? 0 : samples.size());
        result.put("message", "Feedback samples are stored into the memory layer and used for later similarity-based prediction correction.");
        return result;
    }

    private boolean isEnabled() {
        return properties.isEnabled()
                && notBlank(properties.getApiKey())
                && notBlank(properties.getBaseUrl())
                && notBlank(properties.getModel());
    }

    private PredictResponse predictByGpt(String content) {
        if (!isEnabled()) {
            return null;
        }
        try {
            String assistantContent = invokeClassificationModel(content);
            if (assistantContent == null || assistantContent.isBlank()) {
                return null;
            }
            return parsePredictResponse(assistantContent, content);
        } catch (Exception ignore) {
            return null;
        }
    }
    
    private PredictResponse predictByLocalModel(String content) {
        if (!notBlank(content) || !notBlank(properties.getLocalPredictUrl())) {
            return null;
        }
        try {
            HttpHeaders headers = defaultJsonHeaders();
            Map<String, Object> body = new HashMap<>();
            body.put("content", content);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
            String rawResponse = restTemplate.postForObject(properties.getLocalPredictUrl(), entity, String.class);
            if (!notBlank(rawResponse)) {
                return null;
            }
            return parsePredictResponse(rawResponse, content);
        } catch (Exception ignore) {
            return null;
        }
    }

    private PredictResponse applyFeedbackOverride(String content, PredictResponse base) {
        if (base == null || content == null || content.isBlank()) {
            return base;
        }

        List<MemoryEntry> memoryEntries = loadFeedbackMemoryEntries();
        if (memoryEntries.isEmpty()) {
            return base;
        }

        // 1 文本规范化 尝试精确匹配
        String normalizedContent = normalizeContent(content);
        for (MemoryEntry entry : memoryEntries) {
            if (normalizedContent.equals(entry.normalizedContent())) {
                return entry.toPredictResponse();
            }
        }

        // 2 精确未命中 给当前评论算 embedding
        List<Double> queryEmbedding = embedText(content);
        if (queryEmbedding == null || queryEmbedding.isEmpty()) {
            return base;
        }

        // 3 给记忆库中的每条样本算 embedding
        List<ScoredEntry> neighbors = new ArrayList<>();
        for (MemoryEntry entry : memoryEntries) {
            if (entry.embedding == null || entry.embedding.isEmpty()) {
                continue;
            }
            // 用余弦相似度找相似反馈样本
            double sim = cosineSimilarity(queryEmbedding, entry.embedding);
            if (sim >= FEEDBACK_SIM_THRESHOLD) {
                neighbors.add(new ScoredEntry(sim, entry));
            }
        }
        neighbors.sort(Comparator.comparingDouble((ScoredEntry item) -> item.similarity).reversed());
        if (neighbors.isEmpty()) {
            return base;
        }
        if (neighbors.size() > FEEDBACK_K) {
            neighbors = new ArrayList<>(neighbors.subList(0, FEEDBACK_K));
        }

        MemoryEntry best = neighbors.get(0).entry;
        PredictResponse corrected = new PredictResponse();
        corrected.setEmotionLabel(weightedChoice(neighbors, MemoryEntry::emotionLabel, defaultEmotion(base)));
        corrected.setProductLabel(weightedChoice(neighbors, MemoryEntry::productLabel, defaultBinary(base.getProductLabel())));
        corrected.setServiceLabel(weightedChoice(neighbors, MemoryEntry::serviceLabel, defaultBinary(base.getServiceLabel())));
        corrected.setKeywords(best.keywords == null || best.keywords.isEmpty()
                ? safeKeywords(base.getKeywords())
                : copyKeywords(best.keywords));
        return corrected;
    }

    private List<MemoryEntry> loadFeedbackMemoryEntries() {
        List<CommentFeedbackRecord> rows = commentMapper.listLearnedFeedbackWithComment();
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }

        List<MemoryEntry> entries = new ArrayList<>();
        Set<String> seenContent = new HashSet<>();
        for (CommentFeedbackRecord row : rows) {
            String content = row == null ? null : row.getContent();
            if (!notBlank(content)) {
                continue;
            }
            String normalized = normalizeContent(content);
            if (!seenContent.add(normalized)) {
                continue;
            }

            List<KeywordSpan> keywords = parseKeywordJson(row.getKeywordsJson());
            List<Double> embedding = embedText(content);
            if (embedding == null || embedding.isEmpty()) {
                embedding = List.of();
            }

            entries.add(new MemoryEntry(
                    content,
                    normalizeEmotion(row.getEmotionLabel() != null ? row.getEmotionLabel() : row.getCommentEmotionLabel()),
                    normalizeBinary(row.getProductLabel() != null ? row.getProductLabel() : row.getCommentProductLabel()),
                    normalizeBinary(row.getServiceLabel() != null ? row.getServiceLabel() : row.getCommentServiceLabel()),
                    keywords,
                    embedding));
        }
        return entries;
    }

    private String invokeClassificationModel(String content) throws Exception {
        HttpHeaders headers = defaultJsonHeaders();

        Map<String, Object> body = new HashMap<>();
        body.put("model", properties.getModel());
        body.put("temperature", 0);
        body.put("stream", false);

        String prompt = """
                请严格按照《标注AGENT.md》的标注规则，对下面这条“中文外卖评论”做标注。

                规则要求：
                - 只根据当前评论本身判断，不参考其他样本
                - 按整句语义理解，不要机械做关键词匹配
                - 先判断商品相关、服务相关，再判断整体情感
                - 商品和服务都可以为 1
                - 情感标签只有一个，按整条评论整体倾向判断
                - 如果同一条评论里同时存在明确正面和明确负面，且两者都比较实质，通常优先判为中性
                - 如果是“好吃/不错/还可以 + 轻微问题”或“明显正面 + 温和建议”，通常优先判为中性，不要机械判负向
                - 例如“菜有点不新鲜，但是肉很好吃”“味道不错，可是没有发票”“汤洒了但面好吃”，整体通常优先判为中性
                - 只有当整条评论的主旨明显是在抱怨、不满、批评、吐槽时，才判为负向

                标签定义：
                - emotion_label: 0=正向, 1=中性, 2=负向
                - product_label: 0=未提到商品相关意见, 1=提到商品相关意见
                - service_label: 0=未提到服务相关意见, 1=提到服务相关意见

                关键词抽取规则：
                - 商品关键词对应原规则里的 product_keywords
                - 服务关键词对应原规则里的 service_keywords
                - 关键词必须一字不差来自原文，必须是连续文本
                - 关键词不能包含标点
                - 多个关键词请拆成数组返回，不要拼成分号字符串
                - 如果没有关键词，返回空数组
                - product_label 与 PRODUCT 类型关键词保持一致
                - service_label 与 SERVICE 类型关键词保持一致

                请只返回一个 JSON 对象，格式必须为：
                {
                  "emotion_label": 0,
                  "product_label": 1,
                  "service_label": 0,
                  "keywords": [
                    {"text": "糖醋排骨好吃", "type": "PRODUCT"},
                    {"text": "20分钟就送到了", "type": "SERVICE"}
                  ]
                }

                额外约束：
                - 不要输出 markdown
                - 不要输出解释
                - 不要输出除 JSON 外的任何文字

                评论内容：
                %s
                """.formatted(content);

        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", """
                你是一个中文外卖评论标注助手。
                你的判定标准以项目中的《标注AGENT.md》为准。
                你必须严格按该标注规范输出结果，并且只返回 JSON。
                """));
        messages.add(Map.of("role", "user", "content", prompt));
        body.put("messages", messages);

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
        String rawResponse = restTemplate.postForObject(properties.getBaseUrl(), entity, String.class);
        return extractAssistantContent(rawResponse);
    }

    private List<Double> embedText(String text) {
        if (!notBlank(text) || !notBlank(properties.getEmbeddingUrl()) || !notBlank(properties.getEmbeddingModel())) {
            return null;
        }
        try {
            HttpHeaders headers = defaultJsonHeaders();
            Map<String, Object> body = new HashMap<>();
            body.put("model", properties.getEmbeddingModel());
            body.put("input", text);

            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
            String rawResponse = restTemplate.postForObject(properties.getEmbeddingUrl(), entity, String.class);
            if (!notBlank(rawResponse)) {
                return null;
            }
            JsonNode root = objectMapper.readTree(rawResponse);
            JsonNode data = root.path("data");
            if (!data.isArray() || data.isEmpty()) {
                return null;
            }
            JsonNode embedding = data.get(0).path("embedding");
            if (!embedding.isArray() || embedding.isEmpty()) {
                return null;
            }
            List<Double> vector = new ArrayList<>(embedding.size());
            for (JsonNode node : embedding) {
                vector.add(node.asDouble());
            }
            return normalizeVector(vector);
        } catch (Exception ignore) {
            return null;
        }
    }

    private PredictResponse parsePredictResponse(String jsonText, String originalContent) throws Exception {
        JsonNode root = objectMapper.readTree(jsonText);
        Integer emotionLabel = asNullableInt(root.get("emotion_label"));
        Integer productLabel = asNullableInt(root.get("product_label"));
        Integer serviceLabel = asNullableInt(root.get("service_label"));

        List<KeywordSpan> spans = new ArrayList<>();
        JsonNode keywords = root.get("keywords");
        if (keywords != null && keywords.isArray()) {
            for (JsonNode item : keywords) {
                String text = safeText(item.path("text").asText(""));
                String type = safeType(item.path("type").asText(""));
                if (text.isBlank() || type.isBlank()) {
                    continue;
                }
                Integer start = asNullableInt(item.get("start"));
                Integer end = asNullableInt(item.get("end"));
                int[] offsets = normalizeOffsets(originalContent, text, start, end);
                spans.add(new KeywordSpan(text, offsets[0], offsets[1], type));
            }
        }

        return new PredictResponse(
                normalizeEmotion(emotionLabel),
                normalizeBinary(productLabel),
                normalizeBinary(serviceLabel),
                deduplicateKeywords(spans));
    }

    private List<KeywordSpan> parseKeywordJson(String keywordsJson) {
        try {
            if (!notBlank(keywordsJson)) {
                return new ArrayList<>();
            }
            List<KeywordSpan> parsed = objectMapper.readValue(keywordsJson, new TypeReference<List<KeywordSpan>>() {});
            return deduplicateKeywords(parsed);
        } catch (Exception ignore) {
            return new ArrayList<>();
        }
    }

    private List<KeywordSpan> deduplicateKeywords(List<KeywordSpan> spans) {
        List<KeywordSpan> result = new ArrayList<>();
        if (spans == null) {
            return result;
        }
        for (KeywordSpan span : spans) {
            if (span == null || !notBlank(span.getText()) || !notBlank(safeType(span.getType()))) {
                continue;
            }
            String text = safeText(span.getText());
            int[] offsets = normalizeOffsets(null, text, span.getStart(), span.getEnd());
            KeywordSpan normalized = new KeywordSpan(text, offsets[0], offsets[1], safeType(span.getType()));
            boolean exists = result.stream().anyMatch(existing ->
                    safeText(existing.getText()).equals(normalized.getText())
                            && safeText(existing.getType()).equals(normalized.getType())
                            && safeInt(existing.getStart()) == safeInt(normalized.getStart())
                            && safeInt(existing.getEnd()) == safeInt(normalized.getEnd()));
            if (!exists) {
                result.add(normalized);
            }
        }
        return result;
    }

    private List<KeywordSpan> copyKeywords(List<KeywordSpan> keywords) {
        List<KeywordSpan> copy = new ArrayList<>();
        if (keywords == null) {
            return copy;
        }
        for (KeywordSpan span : keywords) {
            if (span == null) {
                continue;
            }
            copy.add(new KeywordSpan(span.getText(), span.getStart(), span.getEnd(), span.getType()));
        }
        return copy;
    }

    private List<KeywordSpan> safeKeywords(List<KeywordSpan> keywords) {
        return deduplicateKeywords(copyKeywords(keywords));
    }

    private int[] normalizeOffsets(String content, String text, Integer start, Integer end) {
        if (content == null) {
            return new int[]{Math.max(0, safeInt(start)), Math.max(0, safeInt(end))};
        }
        if (start != null && end != null
                && start >= 0
                && end >= start
                && end <= content.length()
                && text.equals(content.substring(start, end))) {
            return new int[]{start, end};
        }
        int idx = content.indexOf(text);
        if (idx >= 0) {
            return new int[]{idx, idx + text.length()};
        }
        return new int[]{Math.max(0, safeInt(start)), Math.max(0, safeInt(end))};
    }

    private String extractAssistantContent(String rawResponse) throws Exception {
        if (rawResponse == null || rawResponse.isBlank()) {
            return null;
        }
        JsonNode root = objectMapper.readTree(rawResponse);
        JsonNode choices = root.path("choices");
        if (!choices.isArray() || choices.isEmpty()) {
            return null;
        }
        JsonNode first = choices.get(0);
        JsonNode messageNode = first.path("message").path("content");
        if (messageNode.isTextual()) {
            return messageNode.asText();
        }
        if (messageNode.isArray()) {
            StringBuilder sb = new StringBuilder();
            for (JsonNode part : messageNode) {
                String text = part.path("text").asText(null);
                if (text != null) {
                    sb.append(text);
                }
            }
            String merged = sb.toString().trim();
            if (!merged.isEmpty()) {
                return merged;
            }
        }
        String deltaContent = first.path("delta").path("content").asText(null);
        return (deltaContent == null || deltaContent.isBlank()) ? null : deltaContent;
    }

    private HttpHeaders defaultJsonHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        headers.setAcceptCharset(List.of(StandardCharsets.UTF_8));
        if (notBlank(properties.getApiKey())) {
            headers.setBearerAuth(properties.getApiKey());
        }
        return headers;
    }

    private Integer asNullableInt(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isInt() || node.isLong()) {
            return node.asInt();
        }
        try {
            return Integer.parseInt(node.asText().trim());
        } catch (Exception ignore) {
            return null;
        }
    }

    private Integer normalizeEmotion(Integer value) {
        if (value == null || value < 0 || value > 2) {
            return 1;
        }
        return value;
    }

    private Integer normalizeBinary(Integer value) {
        if (value == null) {
            return 0;
        }
        return value == 1 ? 1 : 0;
    }

    private int defaultEmotion(PredictResponse base) {
        return normalizeEmotion(base.getEmotionLabel());
    }

    private int defaultBinary(Integer value) {
        return normalizeBinary(value);
    }

    private String safeText(String value) {
        return value == null ? "" : value.trim();
    }

    private String safeType(String type) {
        if (type == null) {
            return "";
        }
        String normalized = type.trim().toUpperCase();
        if ("PRODUCT".equals(normalized) || "SERVICE".equals(normalized)) {
            return normalized;
        }
        return "";
    }

    private int safeInt(Integer value) {
        return value == null ? 0 : value;
    }

    private boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private String normalizeContent(String content) {
        return content == null ? "" : content.replaceAll("\\s+", " ").trim();
    }

    private int weightedChoice(List<ScoredEntry> neighbors, LabelAccessor accessor, int defaultValue) {
        Map<Integer, Double> votes = new HashMap<>();
        for (ScoredEntry entry : neighbors) {
            int value = accessor.get(entry.entry);
            votes.merge(value, Math.max(entry.similarity, 1e-6D), Double::sum);
        }
        return votes.entrySet().stream()
                .max((a, b) -> {
                    int scoreCompare = Double.compare(a.getValue(), b.getValue());
                    if (scoreCompare != 0) {
                        return scoreCompare;
                    }
                    return Integer.compare(b.getKey(), a.getKey());
                })
                .map(Map.Entry::getKey)
                .orElse(defaultValue);
    }

    private List<Double> normalizeVector(List<Double> vector) {
        double sum = 0D;
        for (Double value : vector) {
            double v = value == null ? 0D : value;
            sum += v * v;
        }
        if (sum <= 0D) {
            return vector;
        }
        double norm = Math.sqrt(sum);
        List<Double> normalized = new ArrayList<>(vector.size());
        for (Double value : vector) {
            normalized.add((value == null ? 0D : value) / norm);
        }
        return normalized;
    }
    
    private double cosineSimilarity(List<Double> left, List<Double> right) {
        if (left == null || right == null || left.isEmpty() || right.isEmpty() || left.size() != right.size()) {
            return -1D;
        }
        double dot = 0D;
        for (int i = 0; i < left.size(); i++) {
            dot += left.get(i) * right.get(i);
        }
        return dot;
    }

    @FunctionalInterface
    private interface LabelAccessor {
        int get(MemoryEntry entry);
    }

    private record ScoredEntry(double similarity, MemoryEntry entry) {
    }

    private record MemoryEntry(
            String content,
            int emotionLabel,
            int productLabel,
            int serviceLabel,
            List<KeywordSpan> keywords,
            List<Double> embedding) {

        private String normalizedContent() {
            return content == null ? "" : content.replaceAll("\\s+", " ").trim();
        }

        private PredictResponse toPredictResponse() {
            return new PredictResponse(
                    emotionLabel,
                    productLabel,
                    serviceLabel,
                    keywords == null ? new ArrayList<>() : new ArrayList<>(keywords));
        }
    }
}
