package com.fitness.metric;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fitness.common.BusinessException;
import com.fitness.common.Result;
import com.fitness.metric.dto.MetricRequest;
import com.fitness.security.UserContext;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/metrics")
public class MetricController {

    private final BodyMetricMapper metricMapper;

    public MetricController(BodyMetricMapper metricMapper) {
        this.metricMapper = metricMapper;
    }

    @GetMapping
    public Result<List<BodyMetric>> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LambdaQueryWrapper<BodyMetric> qw = new LambdaQueryWrapper<BodyMetric>()
                .eq(BodyMetric::getUserId, UserContext.userId())
                .orderByAsc(BodyMetric::getRecordDate);
        if (from != null) {
            qw.ge(BodyMetric::getRecordDate, from);
        }
        if (to != null) {
            qw.le(BodyMetric::getRecordDate, to);
        }
        return Result.ok(metricMapper.selectList(qw));
    }

    @PostMapping
    public Result<BodyMetric> upsert(@jakarta.validation.Valid @RequestBody MetricRequest req) {
        if (req.weightKg() == null && req.bodyFatPct() == null) {
            throw new BusinessException(400, "体重和体脂至少填一个");
        }
        Long userId = UserContext.userId();
        LocalDate date = req.recordDate() == null ? LocalDate.now() : req.recordDate();
        BodyMetric existing = metricMapper.selectOne(new LambdaQueryWrapper<BodyMetric>()
                .eq(BodyMetric::getUserId, userId)
                .eq(BodyMetric::getRecordDate, date));
        if (existing != null) {
            existing.setWeightKg(req.weightKg());
            existing.setBodyFatPct(req.bodyFatPct());
            metricMapper.updateById(existing);
            return Result.ok(existing);
        }
        BodyMetric m = new BodyMetric();
        m.setUserId(userId);
        m.setRecordDate(date);
        m.setWeightKg(req.weightKg());
        m.setBodyFatPct(req.bodyFatPct());
        metricMapper.insert(m);
        return Result.ok(m);
    }
}
