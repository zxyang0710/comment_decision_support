package com.zxyang.controller;

import com.zxyang.pojo.Comment;
import com.zxyang.pojo.CommentBatchUploadDTO;
import com.zxyang.pojo.CommentFeedbackQueryParam;
import com.zxyang.pojo.CommentFeedbackRequest;
import com.zxyang.pojo.CommentQueryParam;
import com.zxyang.pojo.CommentStats;
import com.zxyang.pojo.KeywordStat;
import com.zxyang.pojo.PageResult;
import com.zxyang.pojo.PredictRequest;
import com.zxyang.pojo.PredictResponse;
import com.zxyang.pojo.Result;
import com.zxyang.service.CommentService;
import com.zxyang.utils.PredictClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/comment")
public class CommentController {

    @Autowired
    private CommentService commentService;

    @Autowired
    private PredictClient predictClient;

    @Autowired
    private com.zxyang.mapper.CommentMapper commentMapper;

    @Autowired
    private com.zxyang.mapper.ModelRefreshTaskMapper modelRefreshTaskMapper;

    @Autowired
    private com.zxyang.mapper.CommentKeywordMapper commentKeywordMapper;

    @GetMapping("/list")
    public Result list(CommentQueryParam param) {
        PageResult<Comment> pageResult = commentService.page(param);
        return Result.success(pageResult);
    }

    @GetMapping("/listByValue")
    public Result listByValue(CommentQueryParam param) {
        PageResult<Comment> pageResult = commentService.listByValue(param);
        return Result.success(pageResult);
    }

    @GetMapping("/stats")
    public Result stats(@RequestParam("userId") Integer userId) {
        if (userId == null) {
            return Result.error("userId cannot be null");
        }
        CommentStats stats = commentMapper.statsByUserId(userId);
        if (stats == null) {
            stats = new CommentStats();
            stats.setTotalCount(0L);
            stats.setPositiveCount(0L);
            stats.setNeutralCount(0L);
            stats.setNegativeCount(0L);
            stats.setProductSuggestCount(0L);
            stats.setServiceSuggestCount(0L);
        }
        String latestLearnedTime = commentMapper.findLatestLearnedTime();
        if (latestLearnedTime != null && !latestLearnedTime.isBlank()) {
            stats.setLastModelRefreshTime(latestLearnedTime);
        }
        return Result.success(stats);
    }

    @GetMapping("/account-advice")
    public Result accountAdvice(@RequestParam("userId") Integer userId,
                                @RequestParam(value = "topK", required = false) Integer topK,
                                @RequestParam(value = "forceRefresh", required = false, defaultValue = "false") Boolean forceRefresh) {
        if (userId == null) {
            return Result.error("userId cannot be null");
        }
        return Result.success(commentService.accountAdvice(userId, topK, Boolean.TRUE.equals(forceRefresh)));
    }

    @DeleteMapping("/batch")
    public Result deleteBatch(@RequestParam("userId") Integer userId, @RequestParam("ids") List<Integer> ids) {
        log.info("Batch delete comments: userId={}, ids={}", userId, ids);
        if (userId == null || ids == null || ids.isEmpty()) {
            return Result.error("invalid params");
        }
        commentMapper.deleteBatch(userId, ids);
        try {
            commentMapper.deleteAdviceCacheByUserId(userId);
        } catch (Exception ex) {
            log.warn("delete advice cache failed in batch delete. userId={}, err={}", userId, ex.getMessage());
        }
        return Result.success("deleted");
    }

    @PostMapping("/predict")
    public Result predict(@RequestBody PredictRequest request) {
        log.info("Single comment predict request: {}", request.getContent());
        PredictResponse prediction = predictClient.predictWithKeywords(request.getContent());
        if (prediction == null) {
            return Result.error("Prediction service call failed");
        }
        return Result.success(prediction);
    }

    @PostMapping("/predict/file")
    public Result predictFile(@RequestParam("file") MultipartFile file, @RequestParam("userId") Integer userId) {
        log.info("Predict file preview: {}, userId={}", file.getOriginalFilename(), userId);
        try {
            List<Comment> list = commentService.predictFile(file, userId);
            return Result.success(list);
        } catch (Exception e) {
            log.error("Predict preview failed", e);
            return Result.error("file parse failed: " + e.getMessage());
        }
    }

    @PostMapping("/upload/single")
    public Result uploadSingle(@RequestBody Comment comment) {
        log.info("Upload single comment: {}", comment);
        commentService.create(comment);
        return Result.success("uploaded");
    }

    @PostMapping("/upload/batch")
    public Result uploadBatch(@RequestBody CommentBatchUploadDTO batchDTO) {
        if (batchDTO.getUserId() == null) {
            return Result.error("userId cannot be null");
        }
        commentService.insertBatch(batchDTO.getRows());
        return Result.success("imported " + batchDTO.getRows().size() + " rows");
    }

    @PostMapping("/feedback")
    public Result submitFeedback(@RequestParam("userId") Integer userId,
                                 @RequestBody CommentFeedbackRequest request) {
        if (userId == null) {
            return Result.error("userId cannot be null");
        }
        return Result.success(commentService.submitFeedback(userId, request));
    }

    @GetMapping("/feedback/list")
    public Result listFeedback(@RequestParam("userId") Integer userId, CommentFeedbackQueryParam param) {
        if (userId == null) {
            return Result.error("userId cannot be null");
        }
        return Result.success(commentService.listFeedback(userId, param));
    }

    @PostMapping("/feedback/triggerLearn")
    public Result triggerFeedbackLearn(@RequestParam("userId") Integer userId,
                                       @RequestBody(required = false) Map<String, Object> body) {
        if (userId == null) {
            return Result.error("userId cannot be null");
        }
        boolean force = body != null && Boolean.TRUE.equals(body.get("force"));
        return Result.success(commentService.triggerFeedbackLearn(userId, force));
    }

    @PostMapping("/keywords/backfill")
    public Result backfillKeywords(@RequestParam(value = "userId", required = false) Integer userId,
                                   @RequestParam(value = "batchSize", required = false) Integer batchSize) {
        return Result.success(commentService.backfillKeywords(userId, batchSize));
    }

    @PostMapping("/keywords/rebuildTable")
    public Result rebuildKeywordTable(@RequestParam(value = "userId", required = false) Integer userId,
                                      @RequestParam(value = "limit", required = false) Integer limit) {
        return Result.success(commentService.rebuildKeywordTable(userId, limit));
    }

    @GetMapping("/keywords/top")
    public Result topKeywords(@RequestParam(value = "userId", required = false) Integer userId,
                              @RequestParam(value = "type", required = false) String type,
                              @RequestParam(value = "limit", required = false) Integer limit) {
        int normalizedLimit = (limit == null || limit <= 0) ? 20 : Math.min(limit, 200);
        String normalizedType = type == null ? null : type.trim().toUpperCase();
        if (normalizedType != null && !normalizedType.isEmpty()
                && !"PRODUCT".equals(normalizedType) && !"SERVICE".equals(normalizedType) && !"ALL".equals(normalizedType)) {
            return Result.error("type must be PRODUCT / SERVICE / ALL");
        }
        if ("ALL".equals(normalizedType)) {
            normalizedType = null;
        }
        List<KeywordStat> rows = commentKeywordMapper.topKeywords(userId, normalizedType, normalizedLimit);
        return Result.success(rows);
    }
}
