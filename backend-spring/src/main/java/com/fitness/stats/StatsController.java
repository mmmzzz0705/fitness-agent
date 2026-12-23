package com.fitness.stats;

import com.fitness.common.BusinessException;
import com.fitness.common.Result;
import com.fitness.security.UserContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/stats")
public class StatsController {

    private final StatsMapper statsMapper;

    public StatsController(StatsMapper statsMapper) {
        this.statsMapper = statsMapper;
    }

    @GetMapping("/overview")
    public Result<Map<String, Object>> overview(@RequestParam(defaultValue = "30d") String range) {
        Long userId = UserContext.userId();
        LocalDateTime from = parseFrom(range);
        Map<String, Object> data = new HashMap<>(statsMapper.overview(userId, from));
        data.put("totalSets", statsMapper.totalSets(userId, from));
        return Result.ok(data);
    }

    @GetMapping("/volume")
    public Result<List<Map<String, Object>>> volume(@RequestParam(defaultValue = "30d") String range) {
        return Result.ok(statsMapper.volumeByDay(UserContext.userId(), parseFrom(range)));
    }

    @GetMapping("/muscle-distribution")
    public Result<List<Map<String, Object>>> muscleDistribution(@RequestParam(defaultValue = "30d") String range) {
        return Result.ok(statsMapper.muscleDistribution(UserContext.userId(), parseFrom(range)));
    }

    @GetMapping("/pr")
    public Result<List<Map<String, Object>>> pr() {
        List<Map<String, Object>> rows = statsMapper.prRows(UserContext.userId());
        Map<Object, Map<String, Object>> best = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            best.putIfAbsent(row.get("exerciseId"), row);
        }
        List<Map<String, Object>> list = new ArrayList<>(best.values());
        for (Map<String, Object> row : list) {
            addEst1rm(row);
        }
        return Result.ok(list);
    }

    @GetMapping("/exercise-history")
    public Result<List<Map<String, Object>>> exerciseHistory(@RequestParam Long exerciseId) {
        return Result.ok(statsMapper.exerciseHistory(UserContext.userId(), exerciseId));
    }

    /** Epley 公式：1RM = w × (1 + reps/30) */
    public static void addEst1rm(Map<String, Object> row) {
        try {
            double w = Double.parseDouble(String.valueOf(row.get("weightKg")));
            int reps = Integer.parseInt(String.valueOf(row.get("reps")));
            double oneRm = w * (1 + reps / 30.0);
            row.put("est1rm", Math.round(oneRm * 10) / 10.0);
        } catch (Exception ignored) {
        }
    }

    private LocalDateTime parseFrom(String range) {
        if (range == null || range.isBlank() || "all".equals(range)) {
            return LocalDateTime.of(2000, 1, 1, 0, 0);
        }
        String r = range.endsWith("d") ? range.substring(0, range.length() - 1) : range;
        try {
            int days = Integer.parseInt(r);
            return LocalDateTime.now().minusDays(days);
        } catch (NumberFormatException e) {
            throw new BusinessException(400, "range 参数格式错误，示例：30d");
        }
    }
}
