package com.zxyang.service.impl;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.event.AnalysisEventListener;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.zxyang.mapper.CommentMapper;
import com.zxyang.mapper.CommentKeywordMapper;
import com.zxyang.mapper.ModelRefreshTaskMapper;
import com.zxyang.pojo.ActionCard;
import com.zxyang.pojo.AccountAdviceResponse;
import com.zxyang.pojo.AdviceCacheRecord;
import com.zxyang.pojo.AdviceTrend;
import com.zxyang.pojo.Comment;
import com.zxyang.pojo.CommentFeedbackQueryParam;
import com.zxyang.pojo.CommentFeedbackRecord;
import com.zxyang.pojo.CommentFeedbackRequest;
import com.zxyang.pojo.CommentImportRow;
import com.zxyang.pojo.CommentKeyword;
import com.zxyang.pojo.CommentQueryParam;
import com.zxyang.pojo.FeedbackLearnSample;
import com.zxyang.pojo.KeywordSpan;
import com.zxyang.pojo.ModelRefreshTask;
import com.zxyang.pojo.PageResult;
import com.zxyang.pojo.PredictResponse;
import com.zxyang.pojo.RiskTopic;
import com.zxyang.pojo.TopicInsight;
import com.zxyang.service.CommentService;
import com.zxyang.utils.LlmClient;
import com.zxyang.utils.PredictClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class CommentServiceImpl implements CommentService {

    @Autowired
    private CommentMapper commentMapper;

    @Autowired
    private CommentKeywordMapper commentKeywordMapper;

    @Autowired
    private PredictClient predictClient;

    @Autowired
    private LlmClient llmClient;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ModelRefreshTaskMapper modelRefreshTaskMapper;

    @Value("${app.feedback.learn-threshold:20}")
    private Integer feedbackLearnThreshold;

    @Value("${app.feedback.async-refresh-enabled:true}")
    private Boolean asyncRefreshEnabled;

    @Value("${app.feedback.refresh-immediately:false}")
    private Boolean refreshImmediately;

    @Value("${app.advice.cache-ttl-minutes:360}")
    private Integer adviceCacheTtlMinutes;

    private final BlockingQueue<Long> refreshQueue = new LinkedBlockingQueue<>();
    private final AtomicBoolean refreshQueued = new AtomicBoolean(false);
    private final ExecutorService refreshExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "feedback-refresh-worker");
        t.setDaemon(true);
        return t;
    });

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATE_TIME_OUTPUT_FORMATTER = DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm:ss");

    @jakarta.annotation.PostConstruct
    private void startRefreshWorker() {
        refreshExecutor.submit(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                Long taskId = null;
                try {
                    taskId = refreshQueue.poll(2, TimeUnit.SECONDS);
                    if (taskId == null) {
                        continue;
                    }
                    markRefreshTaskRunning(taskId);
                    refreshPredictionsForAllComments(taskId);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                } catch (Exception ex) {
                    log.warn("Async global refresh failed. taskId={}, err={}", taskId, ex.getMessage());
                    markRefreshTaskFailed(taskId, 0, 0, ex.getMessage());
                } finally {
                    refreshQueued.set(false);
                }
            }
        });
    }

    @jakarta.annotation.PreDestroy
    private void stopRefreshWorker() {
        refreshExecutor.shutdownNow();
    }

    /** 从多个候选字符串中取第一个非空值，用于兼容导入文件里的不同列名。 */
    private static String firstNonBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) {
                return v;
            }
        }
        return "";
    }

    /** 从多个候选整数中取第一个非空值，用于兼容导入文件里的不同列名。 */
    private static Integer firstNonNull(Integer... values) {
        if (values == null) {
            return null;
        }
        for (Integer v : values) {
            if (v != null) {
                return v;
            }
        }
        return null;
    }

    /** 分页查询评论列表，并补齐每条评论的关键词高亮信息。 */
    @Override
    public PageResult<Comment> page(CommentQueryParam param) {
        PageHelper.startPage(param.getPageNum(), param.getPageSize());
        List<Comment> list = commentMapper.list(param);
        hydrateKeywords(list);
        Page<Comment> page = (Page<Comment>) list;
        return new PageResult<>(page.getTotal(), page.getResult());
    }

    /** 新增单条评论，并把关键词同步写入关键词表。 */
    @Override
    public void create(Comment comment) {
        if (comment.getLikeCount() == null) {
            comment.setLikeCount(0);
        }
        if (comment.getPublishTime() == null) {
            comment.setPublishTime(LocalDate.now());
        }
        commentMapper.insert(comment);
        syncCommentKeywords(comment.getId(), comment.getKeywords());
        invalidateAdviceCache(comment == null ? null : comment.getUserId());
    }

    /** 批量新增评论，并把每条评论的关键词同步写入关键词表。 */
    @Override
    public void insertBatch(List<Comment> list) {
        if (list != null && !list.isEmpty()) {
            for (Comment comment : list) {
                if (comment == null) {
                    continue;
                }
                if (comment.getLikeCount() == null) {
                    comment.setLikeCount(0);
                }
                if (comment.getPublishTime() == null) {
                    comment.setPublishTime(LocalDate.now());
                }
            }
            for (Comment comment : list) {
                if (comment == null) {
                    continue;
                }
                commentMapper.insert(comment);
                syncCommentKeywords(comment.getId(), comment.getKeywords());
            }
            Set<Integer> userIds = new HashSet<>();
            for (Comment comment : list) {
                if (comment != null && comment.getUserId() != null) {
                    userIds.add(comment.getUserId());
                }
            }
            if (userIds.isEmpty()) {
                invalidateAdviceCache(null);
            } else {
                for (Integer uid : userIds) {
                    invalidateAdviceCache(uid);
                }
            }
        }
    }

    /** 解析上传文件并生成预测预览结果，不直接入库。 */
    @Override
    public List<Comment> predictFile(MultipartFile file, Integer userId) throws Exception {
        List<Comment> list = new ArrayList<>();

        EasyExcel.read(file.getInputStream(), CommentImportRow.class, new AnalysisEventListener<CommentImportRow>() {
            @Override
            public void invoke(CommentImportRow data, AnalysisContext context) {
                Comment comment = new Comment();
                comment.setUserId(userId);

                String rawContent = firstNonBlank(
                        data.getContent(),
                        data.getText(),
                        data.getComment(),
                        data.getCommentContent(),
                        data.getContentZh());
                comment.setContent(rawContent);

                comment.setEmotionLabel(firstNonNull(data.getEmotionLabel(), data.getEmotionLabelCamel()));
                comment.setProductLabel(firstNonNull(data.getProductLabel(), data.getProductLabelCamel()));
                comment.setServiceLabel(firstNonNull(data.getServiceLabel(), data.getServiceLabelCamel()));

                Integer likeCount = firstNonNull(data.getLikeCount(), data.getLikeCountCamel());
                comment.setLikeCount(likeCount != null ? likeCount : 0);

                String publishTime = firstNonBlank(data.getPublishTime(), data.getPublishTimeCamel(),
                        data.getPublishTimeZh());
                if (!publishTime.isEmpty()) {
                    try {
                        comment.setPublishTime(LocalDate.parse(publishTime, DATE_TIME_FORMATTER));
                    } catch (Exception e) {
                        comment.setPublishTime(LocalDate.now());
                    }
                } else {
                    comment.setPublishTime(LocalDate.now());
                }
                list.add(comment);
            }

            @Override
            public void doAfterAllAnalysed(AnalysisContext context) {
            }
        }).sheet().doRead();

        List<Integer> predictIdx = new ArrayList<>();
        List<String> contents = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            String c = list.get(i).getContent();
            if (c != null && !c.trim().isEmpty()) {
                predictIdx.add(i);
                contents.add(c);
            }
        }

        if (!contents.isEmpty()) {
            List<PredictResponse> predictions = predictClient.predictBatchWithKeywords(contents);
            if (predictions != null && predictions.size() == contents.size()) {
                for (int i = 0; i < predictions.size(); i++) {
                    PredictResponse pred = predictions.get(i);
                    if (pred == null) {
                        continue;
                    }
                    Comment target = list.get(predictIdx.get(i));
                    target.setEmotionLabel(pred.getEmotionLabel());
                    target.setProductLabel(pred.getProductLabel());
                    target.setServiceLabel(pred.getServiceLabel());
                    target.setKeywords(pred.getKeywords());
                }
            }
        }

        return list;
    }

    /** 按综合价值规则排序评论，优先展示更值得关注的评论。 */
    @Override
    public PageResult<Comment> listByValue(CommentQueryParam param) {
        if (param == null || param.getUserId() == null) {
            return new PageResult<>(0L, Collections.emptyList());
        }

        Integer maxLikes = commentMapper.getMaxLikeCount(param.getUserId());
        int maxLikeCount = maxLikes == null ? 0 : maxLikes;

        CommentQueryParam queryParam = new CommentQueryParam();
        queryParam.setUserId(param.getUserId());
        queryParam.setEmotionLabel(param.getEmotionLabel());
        queryParam.setProductLabel(param.getProductLabel());
        queryParam.setServiceLabel(param.getServiceLabel());
        queryParam.setContent(param.getContent());
        queryParam.setLikeCountMin(param.getLikeCountMin());
        queryParam.setLikeCountMax(param.getLikeCountMax());
        queryParam.setPublishDateStart(param.getPublishDateStart());
        queryParam.setPublishDateEnd(param.getPublishDateEnd());
        queryParam.setSortMode(param.getSortMode());

        List<Comment> list = commentMapper.list(queryParam);
        hydrateKeywords(list);

        LocalDate now = LocalDate.now();
        final double t = (param.getT() != null) ? param.getT() : 90.0;
        final double wEmotion = (param.getWEmotion() != null) ? param.getWEmotion() : 0.25;
        final double wProduct = (param.getWProduct() != null) ? param.getWProduct() : 0.2;
        final double wService = (param.getWService() != null) ? param.getWService() : 0.2;
        final double wLike = (param.getWLike() != null) ? param.getWLike() : 0.25;
        final double wTime = (param.getWTime() != null) ? param.getWTime() : 0.1;

        List<Comment> sorted = new ArrayList<>(list);
        sorted.sort(Comparator.comparingDouble((Comment c) -> {
            double emotionScore;
            Integer e = c.getEmotionLabel();
            if (e == null) {
                emotionScore = 0.0;
            } else if (e == 0) {
                emotionScore = 0.4;
            } else if (e == 1) {
                emotionScore = 0.7;
            } else {
                emotionScore = 1.0;
            }

            double productScore = (c.getProductLabel() != null && c.getProductLabel() == 1) ? 1.0 : 0.0;
            double serviceScore = (c.getServiceLabel() != null && c.getServiceLabel() == 1) ? 1.0 : 0.0;

            int likes = c.getLikeCount() == null ? 0 : c.getLikeCount();
            double likeNorm = maxLikeCount <= 0 ? 0.0 : Math.log(likes + 1.0) / Math.log(maxLikeCount + 1.0);

            LocalDate publish = c.getPublishTime();
            long days = publish == null ? 0 : ChronoUnit.DAYS.between(publish, now);
            if (days < 0) {
                days = 0;
            }
            double timeliness = Math.exp(-days / t);

            return wEmotion * emotionScore + wProduct * productScore + wService * serviceScore + wLike * likeNorm
                    + wTime * timeliness;
        }).reversed());

        int pageNum = (param.getPageNum() == null || param.getPageNum() <= 0) ? 1 : param.getPageNum();
        int pageSize = (param.getPageSize() == null || param.getPageSize() <= 0) ? 10 : param.getPageSize();
        int fromIndex = Math.max(0, (pageNum - 1) * pageSize);
        if (fromIndex >= sorted.size()) {
            return new PageResult<>((long) sorted.size(), Collections.emptyList());
        }
        int toIndex = Math.min(sorted.size(), fromIndex + pageSize);
        return new PageResult<>((long) sorted.size(), new ArrayList<>(sorted.subList(fromIndex, toIndex)));
    }

    /** 生成账号级评论分析、风险结论和改进建议。 */
    @Override
    public AccountAdviceResponse accountAdvice(Integer userId, Integer topK, boolean forceRefresh) {
        int normalizedTopK = 3;
        if (!forceRefresh) {
            AccountAdviceResponse cached = loadAdviceFromCache(userId, normalizedTopK);
            if (cached != null) {
                return cached;
            }
        }

        List<Comment> comments = commentMapper.listByUserId(userId);
        if (comments == null) {
            comments = new ArrayList<>();
        }

        long total = comments.size();
        long negativeCount = comments.stream().filter(c -> c.getEmotionLabel() != null && c.getEmotionLabel() == 2)
                .count();
        double negativeRatio = total == 0 ? 0D : (double) negativeCount / total;
        List<TopicInsight> topicInsights = extractTopicInsights(comments, normalizedTopK, total);
        List<RiskTopic> topics = topicInsights.stream()
                .map(item -> new RiskTopic(item.getTopic(), item.getCount(), item.getRatio()))
                .toList();
        AdviceTrend trend = buildTrend(comments);
        String riskLevel = evaluateRiskLevel(negativeRatio);

        AccountAdviceResponse response = new AccountAdviceResponse();
        response.setConclusion(buildConclusion(riskLevel, negativeRatio, total, topicInsights, trend));
        response.setRiskLevel(riskLevel);
        response.setNegativeRatio(negativeRatio);
        response.setSampleSize(total);
        response.setTopRiskTopics(topics);
        response.setTopicInsights(topicInsights);
        response.setTrend(trend);
        response.setUpdatedAt(LocalDateTime.now().format(DATE_TIME_OUTPUT_FORMATTER));

        LlmClient.AdviceResult llmAdvice = llmClient.generateInsightAdvice(negativeRatio, topics, topicInsights, total);
        if (llmAdvice != null && llmAdvice.getSuggestions() != null && !llmAdvice.getSuggestions().isEmpty()) {
            response.setImprovementSuggestions(llmAdvice.getSuggestions());
            response.setSuggestionSource(llmAdvice.getProvider());
            response.setModelName(llmAdvice.getModelName());
        } else {
            response.setImprovementSuggestions(buildFallbackSuggestionLines(negativeRatio, topicInsights));
            response.setSuggestionSource("fallback");
            response.setModelName("rule-based");
        }
        response.setActionCards(buildActionCards(negativeRatio, topicInsights, response.getImprovementSuggestions()));
        saveAdviceToCache(userId, normalizedTopK, response);
        return response;
    }

    /** 提交用户反馈，并在达到阈值时自动触发反馈学习。 */
    @Override
    @Transactional
    public Map<String, Object> submitFeedback(Integer userId, CommentFeedbackRequest request) {
        Map<String, Object> result = new HashMap<>();
        if (userId == null || request == null || request.getCommentId() == null) {
            result.put("status", "invalid_param");
            return result;
        }

        Comment existing = commentMapper.getByIdAndUserId(request.getCommentId(), userId);
        if (existing == null) {
            result.put("status", "comment_not_found");
            return result;
        }

        CommentFeedbackRecord record = new CommentFeedbackRecord();
        record.setCommentId(request.getCommentId());
        record.setUserId(userId);
        record.setEmotionLabel(request.getEmotionLabel());
        record.setProductLabel(request.getProductLabel());
        record.setServiceLabel(request.getServiceLabel());
        record.setReason(request.getReason());
        record.setStatus("PENDING");
        record.setCreateTime(LocalDateTime.now());
        record.setKeywordsJson(serializeFeedbackKeywords(request.getKeywords()));
        commentMapper.insertFeedback(record);

        if (request.getEmotionLabel() != null
                || request.getProductLabel() != null
                || request.getServiceLabel() != null
                || request.getKeywords() != null) {
            Comment patch = new Comment();
            patch.setId(request.getCommentId());
            patch.setEmotionLabel(request.getEmotionLabel());
            patch.setProductLabel(request.getProductLabel());
            patch.setServiceLabel(request.getServiceLabel());
            commentMapper.updateLabelsById(patch);
            if (request.getKeywords() != null) {
                syncCommentKeywords(request.getCommentId(), request.getKeywords());
            }
        }

        int pending = safePendingCount(userId);
        result.put("feedbackId", record.getId());
        result.put("pendingCount", pending);
        result.put("threshold", getThreshold());
        result.put("learnTriggered", false);
        invalidateAdviceCache(userId);

        if (pending >= getThreshold()) {
            result.putAll(doFeedbackLearn(userId, false));
        }
        return result;
    }

    /** 分页查询当前用户的反馈记录。 */
    @Override
    public PageResult<CommentFeedbackRecord> listFeedback(Integer userId, CommentFeedbackQueryParam param) {
        if (userId == null) {
            return new PageResult<>(0L, new ArrayList<>());
        }
        if (param == null) {
            param = new CommentFeedbackQueryParam();
        }
        param.setUserId(userId);

        PageHelper.startPage(param.getPageNum(), param.getPageSize());
        List<CommentFeedbackRecord> list = commentMapper.listFeedbackByUser(param);
        Page<CommentFeedbackRecord> page = (Page<CommentFeedbackRecord>) list;
        return new PageResult<>(page.getTotal(), page.getResult());
    }

    /** 手动触发一次反馈学习，可选择是否忽略阈值限制。 */
    @Override
    @Transactional
    public Map<String, Object> triggerFeedbackLearn(Integer userId, boolean force) {
        return doFeedbackLearn(userId, force);
    }

    /** 为缺失关键词的评论批量补抽关键词。 */
    @Override
    public Map<String, Object> backfillKeywords(Integer userId, Integer batchSize) {
        int size = (batchSize == null || batchSize <= 0) ? 200 : Math.min(batchSize, 1000);
        int beforeMissing = safeMissingKeywordCount(userId);

        int rounds = 0;
        int scanned = 0;
        int updated = 0;
        int failed = 0;

        while (true) {
            List<Comment> batch = commentMapper.listMissingKeywords(userId, size);
            if (batch == null || batch.isEmpty()) {
                break;
            }
            rounds++;

            List<Comment> predictRows = new ArrayList<>();
            List<String> predictContents = new ArrayList<>();

            int roundUpdated = 0;
            for (Comment row : batch) {
                if (row == null || row.getId() == null) {
                    failed++;
                    continue;
                }
                scanned++;
                String content = row.getContent() == null ? "" : row.getContent().trim();
                if (content.isEmpty()) {
                    if (updateCommentKeywords(row.getId(), new ArrayList<>())) {
                        updated++;
                        roundUpdated++;
                    } else {
                        failed++;
                    }
                    continue;
                }
                predictRows.add(row);
                predictContents.add(content);
            }

            if (!predictContents.isEmpty()) {
                List<PredictResponse> predictions = predictClient.predictBatchWithKeywords(predictContents);
                if (predictions != null && predictions.size() == predictContents.size()) {
                    for (int i = 0; i < predictions.size(); i++) {
                        Comment row = predictRows.get(i);
                        PredictResponse pred = predictions.get(i);
                        List<KeywordSpan> spans = pred == null ? new ArrayList<>() : pred.getKeywords();
                        if (updateCommentKeywords(row.getId(), spans)) {
                            updated++;
                            roundUpdated++;
                        } else {
                            failed++;
                        }
                    }
                } else {
                    for (Comment row : predictRows) {
                        PredictResponse pred = predictClient.predictWithKeywords(row.getContent());
                        if (pred == null) {
                            failed++;
                            continue;
                        }
                        if (updateCommentKeywords(row.getId(), pred.getKeywords())) {
                            updated++;
                            roundUpdated++;
                        } else {
                            failed++;
                        }
                    }
                }
            }

            // Avoid endless loop when the same rows keep failing to update.
            if (roundUpdated == 0) {
                break;
            }
        }

        int afterMissing = safeMissingKeywordCount(userId);
        Map<String, Object> result = new HashMap<>();
        result.put("status", afterMissing == 0 ? "done" : "partial");
        result.put("userId", userId);
        result.put("batchSize", size);
        result.put("beforeMissing", beforeMissing);
        result.put("afterMissing", afterMissing);
        result.put("rounds", rounds);
        result.put("scanned", scanned);
        result.put("updated", updated);
        result.put("failed", failed);
        if (updated > 0) {
            invalidateAdviceCache(userId);
        }
        return result;
    }

    /** 重建关键词表结构数据，修复历史数据缺失或不一致问题。 */
    @Override
    public Map<String, Object> rebuildKeywordTable(Integer userId, Integer limit) {
        int max = (limit == null || limit <= 0) ? Integer.MAX_VALUE : limit;
        List<Comment> comments = (userId == null) ? commentMapper.listAllComments()
                : commentMapper.listByUserId(userId);
        int scanned = 0;
        int rebuilt = 0;
        for (Comment row : comments) {
            if (row == null || row.getId() == null) {
                continue;
            }
            if (scanned >= max) {
                break;
            }
            scanned++;
            List<CommentKeyword> rows = commentKeywordMapper.listByCommentId(row.getId());
            if (rows == null || rows.isEmpty()) {
                syncCommentKeywords(row.getId(), new ArrayList<>());
            }
            rebuilt++;
        }
        Map<String, Object> result = new HashMap<>();
        result.put("status", "done");
        result.put("userId", userId);
        result.put("limit", limit);
        result.put("scanned", scanned);
        result.put("rebuilt", rebuilt);
        return result;
    }

    /** 执行反馈学习主流程：阈值判断、样本组装、状态更新和历史评论刷新。 */
    private Map<String, Object> doFeedbackLearn(Integer userId, boolean force) {
        Map<String, Object> result = new HashMap<>();
        result.put("learnTriggered", false);
        if (userId == null) {
            result.put("status", "invalid_user");
            return result;
        }

        // 第 1 步：先判断待学习反馈数量是否达到阈值。
        // 如果 force=false 且还没达到阈值，则这些反馈继续保持 PENDING 状态，不进入记忆层。
        int pending = safePendingCount(userId);
        result.put("pendingCount", pending);
        result.put("threshold", getThreshold());

        if (!force && pending < getThreshold()) {
            result.put("status", "waiting");
            return result;
        }

        List<CommentFeedbackRecord> pendingRows = commentMapper.listPendingFeedbackWithComment(userId);
        if (pendingRows == null || pendingRows.isEmpty()) {
            result.put("status", "no_pending_feedback");
            return result;
        }

        // 第 2 步：把待学习反馈组装成可学习样本。
        // 每个样本都包含：原评论文本 + 修正后的标签 + 当前关键词标注。
        List<FeedbackLearnSample> samples = new ArrayList<>();
        List<Long> ids = new ArrayList<>();
        for (CommentFeedbackRecord row : pendingRows) {
            if (row == null || row.getId() == null || row.getContent() == null || row.getContent().isBlank()) {
                continue;
            }
            Integer emotion = row.getEmotionLabel() != null ? row.getEmotionLabel() : row.getCommentEmotionLabel();
            Integer product = row.getProductLabel() != null ? row.getProductLabel() : row.getCommentProductLabel();
            Integer service = row.getServiceLabel() != null ? row.getServiceLabel() : row.getCommentServiceLabel();
            List<CommentKeyword> rows = commentKeywordMapper.listByCommentId(row.getCommentId());
            List<KeywordSpan> keywords = mapKeywordRows(rows);
            samples.add(new FeedbackLearnSample(row.getContent(), emotion, product, service, keywords));
            ids.add(row.getId());
        }

        if (samples.isEmpty()) {
            result.put("status", "no_valid_samples");
            return result;
        }

        // 第 3 步：把这一批样本交给预测/记忆层处理。
        // 当前设计里，这一步不是重新训练主干模型参数，
        // 而是把反馈样本吸收到轻量级反馈记忆层中。
        String batchId = "fb_" + userId + "_" + UUID.randomUUID().toString().replace("-", "");
        Map<String, Object> learnResp = predictClient.learnFromFeedback(samples, batchId);
        if (learnResp == null) {
            result.put("status", "learn_service_failed");
            return result;
        }

        // 第 4 步：学习成功后，把这批反馈状态改成 LEARNED，
        // 后续预测时就可以把它们当作正式生效的记忆样本来查询。
        commentMapper.markFeedbackLearned(ids, batchId);
        commentMapper.deleteAllAdviceCache();

        // 第 5 步：按配置决定是否刷新历史评论。
        // - sync：当前请求里立即同步重刷所有已入库评论
        // - async_queued：放入后台队列，异步重刷所有已入库评论
        // - skip：暂时不刷新历史评论，只让后续新预测使用这批新记忆
        boolean refreshedSync = false;
        boolean refreshQueuedOk = false;
        Long refreshTaskId = null;
        if (Boolean.TRUE.equals(refreshImmediately)) {
            refreshTaskId = createRefreshTask(null, batchId, "sync", "RUNNING", LocalDateTime.now());
            refreshPredictionsForAllComments(refreshTaskId);
            refreshedSync = true;
        } else if (Boolean.TRUE.equals(asyncRefreshEnabled)) {
            refreshTaskId = enqueueRefresh(batchId);
            refreshQueuedOk = refreshTaskId != null;
        }

        result.put("learnTriggered", true);
        result.put("status", String.valueOf(learnResp.getOrDefault("status", "learned")));
        result.put("batchId", batchId);
        result.put("appliedFeedback", ids.size());
        result.put("pendingCount", safePendingCount(userId));
        result.put("refreshMode", refreshedSync ? "sync" : (refreshQueuedOk ? "async_queued" : "skip"));
        result.put("refreshTaskId", refreshTaskId);
        result.put("learnMode", learnResp.getOrDefault("mode", "local_model"));
        result.put("learnMessage", learnResp.get("message"));
        return result;
    }

    /** 将全量重刷任务放入后台队列，等待异步执行。 */
    private Long enqueueRefresh(String batchId) {
        if (!refreshQueued.compareAndSet(false, true)) {
            return null;
        }
        Long taskId = createRefreshTask(null, batchId, "async", "QUEUED", null);
        if (taskId == null) {
            refreshQueued.set(false);
            return null;
        }
        boolean offered = refreshQueue.offer(taskId);
        if (!offered) {
            refreshQueued.set(false);
            markRefreshTaskFailed(taskId, 0, 0, "queue_offer_failed");
            return null;
        }
        return taskId;
    }

    /** 重新预测所有已入库评论，并回写新的标签和关键词。 */
    private void refreshPredictionsForAllComments(Long taskId) {
        try {
            List<Comment> comments = commentMapper.listAllComments();
            if (comments == null || comments.isEmpty()) {
                markRefreshTaskSuccess(taskId, 0, 0);
                return;
            }
            List<String> contents = new ArrayList<>(comments.size());
            for (Comment c : comments) {
                contents.add(c.getContent() == null ? "" : c.getContent());
            }

            List<PredictResponse> predictions = predictClient.predictBatchWithKeywords(contents);
            if (predictions == null || predictions.size() != comments.size()) {
                markRefreshTaskFailed(taskId, comments.size(), 0, "predict_batch_failed");
                return;
            }

            int successCount = 0;
            for (int i = 0; i < comments.size(); i++) {
                Comment source = comments.get(i);
                PredictResponse pred = predictions.get(i);
                if (source == null || source.getId() == null || pred == null) {
                    continue;
                }
                Comment patch = new Comment();
                patch.setId(source.getId());
                patch.setEmotionLabel(pred.getEmotionLabel());
                patch.setProductLabel(pred.getProductLabel());
                patch.setServiceLabel(pred.getServiceLabel());
                commentMapper.updateLabelsById(patch);
                syncCommentKeywords(source.getId(), pred.getKeywords());
                successCount++;
            }
            commentMapper.deleteAllAdviceCache();
            markRefreshTaskSuccess(taskId, comments.size(), successCount);
        } catch (Exception ex) {
            log.warn("refresh all predictions failed. taskId={}, err={}", taskId, ex.getMessage());
            markRefreshTaskFailed(taskId, 0, 0, ex.getMessage());
        }
    }

    /** 创建一条模型刷新任务记录。 */
    private Long createRefreshTask(Integer userId, String batchId, String refreshMode, String status,
            LocalDateTime startTime) {
        if (userId == null) {
            return null;
        }
        ModelRefreshTask task = new ModelRefreshTask();
        task.setUserId(userId);
        task.setBatchId(batchId);
        task.setTriggerSource("feedback");
        task.setRefreshMode(refreshMode);
        task.setStatus(status);
        task.setTotalComments(0);
        task.setSuccessCount(0);
        task.setStartTime(startTime);
        modelRefreshTaskMapper.insert(task);
        return task.getId();
    }

    /** 把刷新任务状态标记为运行中。 */
    private void markRefreshTaskRunning(Long taskId) {
        if (taskId == null) {
            return;
        }
        try {
            modelRefreshTaskMapper.markRunning(taskId, LocalDateTime.now());
        } catch (Exception ex) {
            log.warn("mark refresh task running failed. taskId={}, err={}", taskId, ex.getMessage());
        }
    }

    /** 把刷新任务状态标记为成功。 */
    private void markRefreshTaskSuccess(Long taskId, int totalComments, int successCount) {
        if (taskId == null) {
            return;
        }
        try {
            modelRefreshTaskMapper.markSuccess(taskId, totalComments, successCount, LocalDateTime.now());
        } catch (Exception ex) {
            log.warn("mark refresh task success failed. taskId={}, err={}", taskId, ex.getMessage());
        }
    }

    /** 把刷新任务状态标记为失败并记录原因。 */
    private void markRefreshTaskFailed(Long taskId, int totalComments, int successCount, String failReason) {
        if (taskId == null) {
            return;
        }
        try {
            modelRefreshTaskMapper.markFailed(taskId, totalComments, successCount, shortText(failReason, 500),
                    LocalDateTime.now());
        } catch (Exception ex) {
            log.warn("mark refresh task failed failed. taskId={}, err={}", taskId, ex.getMessage());
        }
    }

    /** 安全更新指定评论的关键词，失败时只记录日志不中断流程。 */
    private boolean updateCommentKeywords(Integer commentId, List<KeywordSpan> keywords) {
        try {
            syncCommentKeywords(commentId, keywords);
            return true;
        } catch (Exception ex) {
            log.warn("update comment keywords failed. id={}, err={}", commentId, ex.getMessage());
            return false;
        }
    }

    /** 为评论列表补齐关键词，用于前端高亮展示。 */
    private void hydrateKeywords(List<Comment> comments) {
        if (comments == null || comments.isEmpty()) {
            return;
        }
        List<Integer> ids = new ArrayList<>();
        for (Comment comment : comments) {
            if (comment != null && comment.getId() != null) {
                ids.add(comment.getId());
            }
        }
        Map<Integer, List<KeywordSpan>> keywordMap = new HashMap<>();
        if (!ids.isEmpty()) {
            List<CommentKeyword> rows = commentKeywordMapper.listByCommentIds(ids);
            if (rows != null && !rows.isEmpty()) {
                for (CommentKeyword row : rows) {
                    if (row == null || row.getCommentId() == null) {
                        continue;
                    }
                    KeywordSpan span = toKeywordSpan(row);
                    if (span == null) {
                        continue;
                    }
                    keywordMap.computeIfAbsent(row.getCommentId(), k -> new ArrayList<>()).add(span);
                }
                for (Map.Entry<Integer, List<KeywordSpan>> entry : keywordMap.entrySet()) {
                    entry.setValue(dedupKeywordSpans(entry.getValue()));
                }
            }
        }
        for (Comment comment : comments) {
            if (comment == null) {
                continue;
            }
            List<KeywordSpan> spans = (comment.getId() == null) ? null : keywordMap.get(comment.getId());
            if (spans != null) {
                comment.setKeywords(spans);
            } else {
                comment.setKeywords(new ArrayList<>());
            }
        }
    }

    /** 把关键词表记录转换成前端可用的关键词区间对象。 */
    private KeywordSpan toKeywordSpan(CommentKeyword row) {
        if (row == null || row.getStartOffset() == null || row.getEndOffset() == null
                || row.getEndOffset() <= row.getStartOffset()) {
            return null;
        }
        String type = row.getKeywordType() == null ? "" : row.getKeywordType().trim().toUpperCase();
        if (!"PRODUCT".equals(type) && !"SERVICE".equals(type)) {
            return null;
        }
        String text = row.getKeywordText() == null ? "" : row.getKeywordText();
        return new KeywordSpan(text, row.getStartOffset(), row.getEndOffset(), type);
    }

    /** 对关键词区间按位置和类型去重。 */
    private List<KeywordSpan> dedupKeywordSpans(List<KeywordSpan> spans) {
        Map<String, KeywordSpan> uniq = new LinkedHashMap<>();
        for (KeywordSpan span : spans) {
            if (span == null || span.getStart() == null || span.getEnd() == null || span.getType() == null) {
                continue;
            }
            String key = span.getStart() + "_" + span.getEnd() + "_" + span.getType();
            uniq.putIfAbsent(key, span);
        }
        return new ArrayList<>(uniq.values());
    }

    /** 把关键词表记录批量映射成关键词区间列表。 */
    private List<KeywordSpan> mapKeywordRows(List<CommentKeyword> rows) {
        if (rows == null || rows.isEmpty()) {
            return new ArrayList<>();
        }
        List<KeywordSpan> spans = new ArrayList<>();
        for (CommentKeyword row : rows) {
            KeywordSpan span = toKeywordSpan(row);
            if (span != null) {
                spans.add(span);
            }
        }
        return dedupKeywordSpans(spans);
    }

    /** 将反馈中的关键词列表序列化为 JSON 字符串。 */
    private String serializeFeedbackKeywords(List<KeywordSpan> keywords) {
        try {
            if (keywords == null) {
                return null;
            }
            return objectMapper.writeValueAsString(keywords);
        } catch (Exception e) {
            log.warn("serialize feedback keywords failed: {}", e.getMessage());
            return null;
        }
    }

    /** 覆盖式同步评论关键词：先删旧关键词，再插入新关键词。 */
    private void syncCommentKeywords(Integer commentId, List<KeywordSpan> keywords) {
        if (commentId == null) {
            return;
        }
        commentKeywordMapper.deleteByCommentId(commentId);
        if (keywords == null || keywords.isEmpty()) {
            return;
        }
        List<CommentKeyword> rows = new ArrayList<>();
        for (KeywordSpan span : keywords) {
            if (span == null || span.getStart() == null || span.getEnd() == null) {
                continue;
            }
            String text = span.getText() == null ? "" : span.getText().trim();
            String type = span.getType() == null ? "" : span.getType().trim().toUpperCase();
            if (text.isEmpty() || text.length() > 200) {
                continue;
            }
            if (!"PRODUCT".equals(type) && !"SERVICE".equals(type)) {
                continue;
            }
            if (span.getEnd() <= span.getStart()) {
                continue;
            }
            CommentKeyword row = new CommentKeyword();
            row.setCommentId(commentId);
            row.setKeywordText(text);
            row.setKeywordType(type);
            row.setStartOffset(span.getStart());
            row.setEndOffset(span.getEnd());
            rows.add(row);
        }
        if (!rows.isEmpty()) {
            commentKeywordMapper.insertBatch(rows);
        }
    }

    /** 读取账号分析缓存，命中且未过期时直接返回。 */
    private AccountAdviceResponse loadAdviceFromCache(Integer userId, Integer topK) {
        if (userId == null || topK == null || getAdviceCacheTtlMinutes() <= 0) {
            return null;
        }
        try {
            AdviceCacheRecord cache = commentMapper.getAdviceCache(userId, topK);
            if (cache == null || cache.getAdviceJson() == null || cache.getAdviceJson().isBlank()) {
                return null;
            }
            if (!isAdviceCacheFresh(cache)) {
                return null;
            }
            return objectMapper.readValue(cache.getAdviceJson(), AccountAdviceResponse.class);
        } catch (Exception e) {
            log.warn("load advice cache failed. userId={}, topK={}, err={}", userId, topK, e.getMessage());
            return null;
        }
    }

    /** 保存账号分析缓存，减少重复生成建议的开销。 */
    private void saveAdviceToCache(Integer userId, Integer topK, AccountAdviceResponse response) {
        if (userId == null || topK == null || response == null || getAdviceCacheTtlMinutes() <= 0) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(response);
            commentMapper.upsertAdviceCache(userId, topK, json, response.getModelName(),
                    response.getSuggestionSource());
        } catch (Exception e) {
            log.warn("save advice cache failed. userId={}, topK={}, err={}", userId, topK, e.getMessage());
        }
    }

    /** 判断账号分析缓存是否仍在有效期内。 */
    private boolean isAdviceCacheFresh(AdviceCacheRecord cache) {
        if (cache == null || cache.getUpdatedAt() == null) {
            return false;
        }
        int ttlMinutes = getAdviceCacheTtlMinutes();
        if (ttlMinutes <= 0) {
            return false;
        }
        return cache.getUpdatedAt().plusMinutes(ttlMinutes).isAfter(LocalDateTime.now());
    }

    /** 获取账号分析缓存 TTL，兼容空配置并保证非负。 */
    private int getAdviceCacheTtlMinutes() {
        if (adviceCacheTtlMinutes == null) {
            return 360;
        }
        return Math.max(0, adviceCacheTtlMinutes);
    }

    /** 失效账号分析缓存，支持按用户或全量清空。 */
    private void invalidateAdviceCache(Integer userId) {
        try {
            if (userId == null) {
                commentMapper.deleteAllAdviceCache();
            } else {
                commentMapper.deleteAdviceCacheByUserId(userId);
            }
        } catch (Exception e) {
            log.warn("invalidate advice cache failed. userId={}, err={}", userId, e.getMessage());
        }
    }

    /** 安全获取当前用户待学习反馈数量。 */
    private int safePendingCount(Integer userId) {
        Integer count = commentMapper.countPendingFeedback(userId);
        return count == null ? 0 : count;
    }

    /** 安全获取当前用户缺失关键词的评论数量。 */
    private int safeMissingKeywordCount(Integer userId) {
        Integer count = commentMapper.countMissingKeywords(userId);
        return count == null ? 0 : count;
    }

    /** 获取反馈学习阈值，兼容空配置和非法值。 */
    private int getThreshold() {
        if (feedbackLearnThreshold == null || feedbackLearnThreshold <= 0) {
            return 20;
        }
        return feedbackLearnThreshold;
    }

    /** 提取高风险主题及示例评论，用于账号分析和改进建议。 */
    private List<TopicInsight> extractTopicInsights(List<Comment> comments, int topK, long totalComments) {
        if (comments == null || comments.isEmpty()) {
            return new ArrayList<>();
        }
        Map<String, Long> counter = new HashMap<>();
        Map<String, List<Comment>> topicComments = new HashMap<>();
        Map<Integer, Comment> commentMap = new HashMap<>();
        List<Integer> commentIds = new ArrayList<>();

        for (Comment comment : comments) {
            if (comment == null || comment.getContent() == null || comment.getContent().isBlank()) {
                continue;
            }
            if (!isRiskComment(comment)) {
                continue;
            }
            if (comment.getId() != null) {
                commentMap.put(comment.getId(), comment);
                commentIds.add(comment.getId());
            }
        }

        if (commentIds.isEmpty()) {
            return new ArrayList<>();
        }

        List<CommentKeyword> keywordRows = commentKeywordMapper.listByCommentIds(commentIds);
        Map<Integer, Set<String>> commentTopics = new HashMap<>();
        for (CommentKeyword row : keywordRows) {
            if (row == null || row.getCommentId() == null) {
                continue;
            }
            Comment comment = commentMap.get(row.getCommentId());
            if (comment == null) {
                continue;
            }
            String normalizedTopic = normalizeTopicKeyword(row.getKeywordText(), row.getKeywordType(),
                    comment.getContent());
            if (normalizedTopic.isBlank()) {
                continue;
            }
            commentTopics.computeIfAbsent(row.getCommentId(), k -> new HashSet<>()).add(normalizedTopic);
        }

        for (Map.Entry<Integer, Set<String>> entry : commentTopics.entrySet()) {
            Comment comment = commentMap.get(entry.getKey());
            if (comment == null) {
                continue;
            }
            for (String topic : entry.getValue()) {
                counter.merge(topic, 1L, Long::sum);
                topicComments.computeIfAbsent(topic, k -> new ArrayList<>()).add(comment);
            }
        }

        return counter.entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
                .limit(topK)
                .map(entry -> {
                    String topic = entry.getKey();
                    long count = entry.getValue();
                    double ratio = totalComments <= 0 ? 0D : (double) count / totalComments;
                    List<String> examples = pickTopicExamples(topicComments.get(topic), 2);
                    return new TopicInsight(topic, count, ratio, examples);
                })
                .toList();
    }

    /** 对关键词进行归一化，合并表达相近的风险主题。 */
    private String normalizeTopicKeyword(String keywordText, String keywordType, String content) {
        String text = keywordText == null ? "" : keywordText.trim();
        if (text.isEmpty()) {
            return "";
        }

        String normalized = text
                .replaceAll("\\s+", "")
                .replace("，", "")
                .replace("。", "")
                .replace(",", "")
                .replace(".", "")
                .trim();
        if (normalized.isEmpty()) {
            return "";
        }

        if (normalized.matches(".*(不好吃|不太好吃|不是很好吃|不怎么好吃|好难吃).*")) {
            return "不好吃";
        }
        if (normalized.matches(".*(不辣|一点都不辣|完全不辣).*")) {
            return "不辣";
        }
        if (normalized.matches(".*(太辣|很辣|辣得不行|辣死了).*")) {
            return "太辣";
        }
        if (normalized.matches(".*(有点硬|偏硬|太硬|米饭有点硬|饼硬|面有点硬).*")) {
            return "偏硬";
        }
        if (normalized.matches(".*(有点凉了|凉了|不热|冷了|有点冷).*")) {
            return "变凉";
        }
        if (normalized.matches(".*(送餐太慢|太慢|很慢|一个多小时|超时|来得太晚).*")) {
            return "送餐慢";
        }
        if (normalized.matches(".*(送餐很快|很快|特别快|超级快|神速|准时).*")) {
            return "送餐快";
        }

        if ("PRODUCT".equalsIgnoreCase(keywordType)) {
            if (normalized.endsWith("不好吃")) {
                return "不好吃";
            }
            if (normalized.endsWith("好吃") && normalized.length() > 4) {
                return normalized;
            }
        }
        if ("SERVICE".equalsIgnoreCase(keywordType)) {
            if (normalized.contains("态度好")) {
                return "态度好";
            }
            if (normalized.contains("态度差") || normalized.contains("态度不好")) {
                return "态度差";
            }
        }

        return normalized;
    }

    /** 为主题挑选若干条代表性评论示例。 */
    private List<String> pickTopicExamples(List<Comment> comments, int maxSize) {
        if (comments == null || comments.isEmpty()) {
            return new ArrayList<>();
        }
        List<Comment> ordered = new ArrayList<>(comments);
        ordered.sort(
                Comparator.comparing(
                        (Comment c) -> c.getPublishTime(),
                        Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(c -> c.getLikeCount() == null ? 0 : c.getLikeCount(),
                                Comparator.reverseOrder()));

        List<String> examples = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Comment comment : ordered) {
            if (comment == null || comment.getContent() == null) {
                continue;
            }
            String normalized = comment.getContent().replaceAll("\\s+", " ").trim();
            if (normalized.isEmpty() || !seen.add(normalized)) {
                continue;
            }
            examples.add(shortText(normalized, 70));
            if (examples.size() >= maxSize) {
                break;
            }
        }
        return examples;
    }

    /** 统计近 7 天和近 30 天的负向趋势。 */
    private AdviceTrend buildTrend(List<Comment> comments) {
        if (comments == null || comments.isEmpty()) {
            return new AdviceTrend("flat", 0D, 0D, 0D, 0L, 0L);
        }
        LocalDate today = LocalDate.now();
        LocalDate start7 = today.minusDays(6);
        LocalDate start30 = today.minusDays(29);

        long total7 = 0L;
        long negative7 = 0L;
        long total30 = 0L;
        long negative30 = 0L;

        for (Comment comment : comments) {
            if (comment == null || comment.getPublishTime() == null) {
                continue;
            }
            LocalDate day = comment.getPublishTime();
            if (day.isAfter(today) || day.isBefore(start30)) {
                continue;
            }

            total30++;
            if (comment.getEmotionLabel() != null && comment.getEmotionLabel() == 2) {
                negative30++;
            }

            if (!day.isBefore(start7)) {
                total7++;
                if (comment.getEmotionLabel() != null && comment.getEmotionLabel() == 2) {
                    negative7++;
                }
            }
        }

        double ratio7 = safeRatio(negative7, total7);
        double ratio30 = safeRatio(negative30, total30);
        double delta = ratio7 - ratio30;
        String direction;
        if (total7 == 0 || total30 == 0) {
            direction = "flat";
            delta = 0D;
        } else if (delta > 0.01) {
            direction = "up";
        } else if (delta < -0.01) {
            direction = "down";
        } else {
            direction = "flat";
        }
        return new AdviceTrend(direction, ratio7, ratio30, delta, total7, total30);
    }

    /** 安全计算比例，避免除零异常。 */
    private double safeRatio(long numerator, long denominator) {
        if (denominator <= 0) {
            return 0D;
        }
        return (double) numerator / denominator;
    }

    /** 根据负向占比评估当前账号风险等级。 */
    private String evaluateRiskLevel(double negativeRatio) {
        if (negativeRatio >= 0.40) {
            return "high";
        }
        if (negativeRatio >= 0.20) {
            return "medium";
        }
        return "low";
    }

    /** 生成账号分析结论文本。 */
    private String buildConclusion(String riskLevel,
            double negativeRatio,
            long totalComments,
            List<TopicInsight> topicInsights,
            AdviceTrend trend) {
        if (totalComments <= 0) {
            return "暂无有效评论样本，建议先积累至少30条评论后再观察风险走势。";
        }

        String riskLevelZh;
        if ("high".equals(riskLevel)) {
            riskLevelZh = "高";
        } else if ("medium".equals(riskLevel)) {
            riskLevelZh = "中";
        } else {
            riskLevelZh = "低";
        }

        String trendText = "近7天与近30天基本持平";
        if (trend != null) {
            if (trend.getLast7dSampleSize() == 0 || trend.getLast30dSampleSize() == 0) {
                trendText = "近7天或近30天样本不足，暂不判断趋势";
            } else {
                double deltaPct = Math.abs(trend.getDelta() * 100);
                if ("up".equals(trend.getDirection())) {
                    trendText = String.format("近7天负面率较近30天上升 %.1f 个百分点", deltaPct);
                } else if ("down".equals(trend.getDirection())) {
                    trendText = String.format("近7天负面率较近30天下降 %.1f 个百分点", deltaPct);
                }
            }
        }

        String topTopicText = "暂无明显高频风险主题";
        if (topicInsights != null && !topicInsights.isEmpty()) {
            TopicInsight top = topicInsights.get(0);
            topTopicText = String.format("当前最主要风险主题是“%s”", top.getTopic());
        }

        return String.format("当前为%s风险，负面占比 %.1f%%（样本 %d 条）；%s，%s。",
                riskLevelZh,
                negativeRatio * 100,
                totalComments,
                trendText,
                topTopicText);
    }

    /** 构建行动卡片，给出优先级、影响和负责人建议。 */
    private List<ActionCard> buildActionCards(double negativeRatio,
            List<TopicInsight> topicInsights,
            List<String> suggestions) {
        List<String> source = new ArrayList<>();
        if (suggestions != null) {
            source.addAll(suggestions.stream()
                    .filter(item -> item != null && !item.isBlank())
                    .toList());
        }
        while (source.size() < 3) {
            source.add(fallbackActionText(source.size(), topicInsights));
        }

        List<ActionCard> cards = new ArrayList<>();
        String[] priorities = new String[] { "P1", "P2", "P3" };
        for (int i = 0; i < 3; i++) {
            String action = source.get(i);
            cards.add(new ActionCard(
                    priorities[i],
                    action,
                    estimateImpactText(negativeRatio, i),
                    inferOwnerRole(action, i)));
        }
        return cards;
    }

    /** 生成兜底动作建议文本。 */
    private String fallbackActionText(int index, List<TopicInsight> topicInsights) {
        String top1 = (topicInsights != null && !topicInsights.isEmpty())
                ? topicInsights.get(0).getTopic()
                : "核心体验问题";
        String top2 = (topicInsights != null && topicInsights.size() > 1)
                ? topicInsights.get(1).getTopic()
                : "服务响应问题";
        if (index <= 0) {
            return "针对“" + top1 + "”建立当日闭环清单，24小时内完成差评回访与补偿策略执行。";
        }
        if (index == 1) {
            return "围绕“" + top2 + "”梳理流程与SOP，定位关键断点并在一周内完成专项优化。";
        }
        return "将高频负面主题纳入周报看板，按周复盘并持续跟踪改进结果。";
    }

    /** 根据建议内容推断更合适的负责角色。 */
    private String inferOwnerRole(String action, int index) {
        String content = action == null ? "" : action;
        if (content.contains("回访") || content.contains("投诉") || content.contains("回复") || content.contains("工单")) {
            return "客服";
        }
        if (content.contains("流程") || content.contains("功能") || content.contains("体验") || content.contains("优化")) {
            return "产品";
        }
        if (content.contains("活动") || content.contains("转化") || content.contains("复购") || content.contains("看板")
                || content.contains("运营")) {
            return "运营";
        }
        if (index == 0) {
            return "客服";
        }
        if (index == 1) {
            return "产品";
        }
        return "运营";
    }

    /** 估算某条建议可能带来的改善幅度。 */
    private String estimateImpactText(double negativeRatio, int index) {
        double ratioPct = Math.max(negativeRatio * 100, 1D);
        if (index == 0) {
            double delta = Math.max(1D, Math.min(8D, ratioPct * 0.25));
            return String.format("预计7天内整体负面率下降约 %.1f 个百分点。", delta);
        }
        if (index == 1) {
            double delta = Math.max(0.8D, Math.min(5D, ratioPct * 0.18));
            return String.format("预计30天内高频主题负面占比下降约 %.1f 个百分点。", delta);
        }
        double delta = Math.max(0.5D, Math.min(3D, ratioPct * 0.12));
        return String.format("预计30天内复发性差评占比下降约 %.1f 个百分点。", delta);
    }

    /** 判断评论是否属于需要重点关注的风险评论。 */
    private boolean isRiskComment(Comment comment) {
        return comment != null
                && comment.getEmotionLabel() != null
                && comment.getEmotionLabel() == 2
                && ((comment.getProductLabel() != null && comment.getProductLabel() == 1)
                        || (comment.getServiceLabel() != null && comment.getServiceLabel() == 1));
    }

    /** 生成规则兜底的改进建议文本。 */
    private List<String> buildFallbackSuggestionLines(double negativeRatio, List<TopicInsight> topics) {
        List<String> suggestions = new ArrayList<>();
        if (topics == null || topics.isEmpty()) {
            suggestions.add("本周先补充评论样本并建立负面评论回访机制，确保问题可追踪。");
            suggestions.add("按周复盘新增差评，沉淀标准化问题分类与责任归属。");
            suggestions.add("优先处理重复出现的问题类型，减少同类问题二次发生。");
            return suggestions;
        }

        int limit = Math.min(3, topics.size());
        for (int i = 0; i < limit; i++) {
            TopicInsight topic = topics.get(i);
            suggestions.add(String.format(
                    "约 %.1f%% 的评论提及“%s”，建议本周落地专项改进并每日跟踪关闭率。",
                    topic.getRatio() * 100,
                    topic.getTopic()));
        }

        if (negativeRatio >= 0.35 && suggestions.size() < 3) {
            suggestions.add(String.format("当前负面占比为 %.1f%%，建议组织跨角色专项复盘并明确负责人。", negativeRatio * 100));
        }
        while (suggestions.size() < 3) {
            suggestions.add(fallbackActionText(suggestions.size(), topics));
        }
        return suggestions;
    }

    /** 对长文本做安全截断，避免日志或结论过长。 */
    private String shortText(String text, int maxLen) {
        if (text == null) {
            return "";
        }
        if (text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, maxLen) + "...";
    }

}
