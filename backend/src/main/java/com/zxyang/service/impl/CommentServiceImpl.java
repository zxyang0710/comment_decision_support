package com.zxyang.service.impl;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.event.AnalysisEventListener;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.zxyang.mapper.CommentMapper;
import com.zxyang.pojo.Comment;
import com.zxyang.pojo.CommentImportRow;
import com.zxyang.pojo.CommentQueryParam;
import com.zxyang.pojo.PageResult;
import com.zxyang.service.CommentService;
import com.zxyang.utils.PredictClient;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class CommentServiceImpl implements CommentService {

    @Autowired
    private CommentMapper commentMapper;

    @Autowired
    private PredictClient predictClient;

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    @Override
    public PageResult<Comment> page(CommentQueryParam param) {
        PageHelper.startPage(param.getPageNum(), param.getPageSize());
        List<Comment> list = commentMapper.list(param);
        Page<Comment> page = (Page<Comment>) list;
        return new PageResult<>(page.getTotal(), page.getResult());
    }

    @Override
    public void create(Comment comment) {
        if (comment.getLikeCount() == null) {
            comment.setLikeCount(0);
        }
        if (comment.getPublishTime() == null) {
            comment.setPublishTime(LocalDate.now());
        }
        commentMapper.insert(comment);
    }

    @Override
    public void insertBatch(List<Comment> list) {
        if (list != null && !list.isEmpty()) {
            commentMapper.insertBatch(list);
        }
    }

    @Override
    public List<Comment> predictFile(MultipartFile file, Integer userId) throws Exception {
        List<Comment> list = new ArrayList<>();

        EasyExcel.read(file.getInputStream(), CommentImportRow.class, new AnalysisEventListener<CommentImportRow>() {
            @Override
            public void invoke(CommentImportRow data, AnalysisContext context) {
                Comment comment = new Comment();
                comment.setUserId(userId);
                comment.setContent(data.getContent());

                // 忽略文件中的 label，调用预测接口
                Map<String, Integer> predictions = predictClient.predict(data.getContent());
                if (predictions != null) {
                    comment.setEmotionLabel(predictions.get("emotionLabel"));
                    comment.setProductLabel(predictions.get("productLabel"));
                    comment.setServiceLabel(predictions.get("serviceLabel"));
                }

                comment.setLikeCount(data.getLikeCount() != null ? data.getLikeCount() : 0);

                if (data.getPublishTime() != null && !data.getPublishTime().isEmpty()) {
                    try {
                        comment.setPublishTime(LocalDate.parse(data.getPublishTime(), DATE_TIME_FORMATTER));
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

        return list;
    }

    @Override
    public PageResult<Comment> listByValue(CommentQueryParam param) {
        if (param == null || param.getUserId() == null) {
            return new PageResult<>(0L, java.util.Collections.emptyList());
        }

        Integer maxLikes = commentMapper.getMaxLikeCount(param.getUserId());
        int maxLikeCount = maxLikes == null ? 0 : maxLikes;

        PageHelper.startPage(param.getPageNum(), param.getPageSize());
        List<Comment> list = commentMapper.list(param);
        Page<Comment> page = (Page<Comment>) list;

        LocalDate now = LocalDate.now();
        // 如果请求中带了权重，则使用请求的值；否则使用默认推荐设置
        final double T = (param.getT() != null) ? param.getT() : 90.0;
        final double wEmotion = (param.getWEmotion() != null) ? param.getWEmotion() : 0.25;
        final double wProduct = (param.getWProduct() != null) ? param.getWProduct() : 0.2;
        final double wService = (param.getWService() != null) ? param.getWService() : 0.2;
        final double wLike = (param.getWLike() != null) ? param.getWLike() : 0.25;
        final double wTime = (param.getWTime() != null) ? param.getWTime() : 0.1;

        List<Comment> sorted = new ArrayList<>(page.getResult());
        sorted.sort(Comparator.comparingDouble((Comment c) -> {
            double emotionScore;
            Integer e = c.getEmotionLabel();
            if (e == null) {
                emotionScore = 0.0;
            } else if (e == 0) {
                emotionScore = 1.0;
            } else if (e == 1) {
                emotionScore = 0.7;
            } else {
                emotionScore = 0.5;
            }

            double productScore = (c.getProductLabel() != null && c.getProductLabel() == 1) ? 0.5 : 0.0;
            double serviceScore = (c.getServiceLabel() != null && c.getServiceLabel() == 1) ? 0.5 : 0.0;

            int likes = c.getLikeCount() == null ? 0 : c.getLikeCount();
            double likeNorm;
            if (maxLikeCount <= 0) {
                likeNorm = 0.0;
            } else {
                likeNorm = Math.log(likes + 1.0) / Math.log(maxLikeCount + 1.0);
            }

            LocalDate publish = c.getPublishTime();
            long days = publish == null ? 0 : ChronoUnit.DAYS.between(publish, now);
            if (days < 0) {
                days = 0;
            }
            double timeliness = Math.exp(-days / T);

            return wEmotion * emotionScore + wProduct * productScore + wService * serviceScore + wLike * likeNorm
                    + wTime * timeliness;
        }).reversed());

        return new PageResult<>(page.getTotal(), sorted);
    }

}
