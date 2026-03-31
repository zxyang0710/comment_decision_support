package com.zxyang.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import com.zxyang.pojo.*;
import com.zxyang.service.CommentService;
import com.zxyang.utils.PredictClient;

import lombok.extern.slf4j.Slf4j;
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

    /**
     * 批量删除
     */
    @DeleteMapping("/batch")
    public Result deleteBatch(@RequestParam("userId") Integer userId, @RequestParam("ids") List<Integer> ids) {
        log.info("批量删除评论: userId={}, ids={}", userId, ids);
        if (userId == null || ids == null || ids.isEmpty()) {
            return Result.error("参数非法");
        }
        commentMapper.deleteBatch(userId, ids);
        return Result.success("删除成功");
    }

    /**
     * 单条文本预测
     */
    @PostMapping("/predict")
    public Result predict(@RequestBody PredictRequest request) {
        log.info("单条评论预测: {}", request.getContent());
        Map<String, Integer> predictions = predictClient.predict(request.getContent());
        if (predictions == null) {
            return Result.error("模型服务调用失败");
        }
        return Result.success(new PredictResponse(
                predictions.get("emotionLabel"),
                predictions.get("productLabel"),
                predictions.get("serviceLabel")));
    }

    /**
     * 文件预测预览（不入库）
     */
    @PostMapping("/predict/file")
    public Result predictFile(@RequestParam("file") MultipartFile file, @RequestParam("userId") Integer userId) {
        log.info("文件预测预览: {}, userId={}", file.getOriginalFilename(), userId);
        try {
            List<Comment> list = commentService.predictFile(file, userId);
            return Result.success(list);
        } catch (Exception e) {
            log.error("预测预览失败", e);
            return Result.error("文件解析失败: " + e.getMessage());
        }
    }

    /**
     * 单条提交入库（带预测结果）
     */
    @PostMapping("/upload/single")
    public Result uploadSingle(@RequestBody Comment comment) {
        log.info("单条评论入库: {}", comment);
        commentService.create(comment);
        return Result.success("上传成功");
    }

    /**
     * 批量提交入库（预览确认后）
     */
    @PostMapping("/upload/batch")
    public Result uploadBatch(@RequestBody CommentBatchUploadDTO batchDTO) {
        log.info("批量评论入库: userId={}, count={}", batchDTO.getUserId(), batchDTO.getRows().size());
        if (batchDTO.getUserId() == null) {
            return Result.error("userId 不能为空");
        }
        commentService.insertBatch(batchDTO.getRows());
        return Result.success("成功导入 " + batchDTO.getRows().size() + " 条评论");
    }
}
