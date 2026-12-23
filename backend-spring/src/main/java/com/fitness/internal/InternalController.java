package com.fitness.internal;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fitness.common.BusinessException;
import com.fitness.common.Result;
import com.fitness.diet.DietRecord;
import com.fitness.diet.DietService;
import com.fitness.diet.dto.AddDietRequest;
import com.fitness.diet.dto.DietDayVO;
import com.fitness.exercise.ExerciseMapper;
import com.fitness.metric.BodyMetric;
import com.fitness.metric.BodyMetricMapper;
import com.fitness.plan.PlanService;
import com.fitness.plan.TrainingPlan;
import com.fitness.plan.dto.PlanRequest;
import com.fitness.profile.ProfileService;
import com.fitness.profile.UserProfile;
import com.fitness.profile.dto.ProfileRequest;
import com.fitness.stats.StatsMapper;
import com.fitness.workout.WorkoutService;
import com.fitness.workout.WorkoutSession;
import com.fitness.workout.dto.AddSetRequest;
import com.fitness.workout.dto.CreateWorkoutRequest;
import com.fitness.workout.dto.WorkoutDetailVO;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 供 Python Agent 回调的内部接口，由 InternalTokenFilter 校验 X-Internal-Token */
@RestController
@RequestMapping("/internal")
public class InternalController {

    private final WorkoutService workoutService;
    private final StatsMapper statsMapper;
    private final ExerciseMapper exerciseMapper;
    private final DietService dietService;
    private final PlanService planService;
    private final ProfileService profileService;
    private final BodyMetricMapper metricMapper;

    public InternalController(WorkoutService workoutService, StatsMapper statsMapper,
                              ExerciseMapper exerciseMapper, DietService dietService,
                              PlanService planService, ProfileService profileService,
                              BodyMetricMapper metricMapper) {
        this.workoutService = workoutService;
        this.statsMapper = statsMapper;
        this.exerciseMapper = exerciseMapper;
        this.dietService = dietService;
        this.planService = planService;
        this.profileService = profileService;
        this.metricMapper = metricMapper;
    }

    @GetMapping("/users/{userId}/profile")
    public Result<UserProfile> getProfile(@PathVariable Long userId) {
        return Result.ok(profileService.get(userId));
    }

    @PutMapping("/users/{userId}/profile")
    public Result<UserProfile> updateProfile(@PathVariable Long userId, @Valid @RequestBody ProfileRequest req) {
        return Result.ok(profileService.update(userId, req));
    }

    @GetMapping("/users/{userId}/workouts")
    public Result<List<com.fitness.workout.WorkoutSession>> workouts(@PathVariable Long userId,
                                                                     @RequestParam(defaultValue = "30") int days) {
        LocalDate from = LocalDate.now().minusDays(Math.max(1, Math.min(days, 365)));
        return Result.ok(workoutService.page(userId, from, null, 1, 50).list());
    }

    @GetMapping("/users/{userId}/workouts/{id}")
    public Result<WorkoutDetailVO> workoutDetail(@PathVariable Long userId, @PathVariable Long id) {
        return Result.ok(workoutService.detail(userId, id));
    }

    @GetMapping("/users/{userId}/stats/overview")
    public Result<Map<String, Object>> overview(@PathVariable Long userId,
                                                @RequestParam(defaultValue = "30d") String range) {
        LocalDateTime from = parseRange(range);
        Map<String, Object> data = new HashMap<>(statsMapper.overview(userId, from));
        data.put("totalSets", statsMapper.totalSets(userId, from));
        return Result.ok(data);
    }

    @GetMapping("/users/{userId}/stats/pr")
    public Result<List<Map<String, Object>>> pr(@PathVariable Long userId) {
        List<Map<String, Object>> rows = statsMapper.prRows(userId);
        Map<Object, Map<String, Object>> best = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            best.putIfAbsent(row.get("exerciseId"), row);
        }
        List<Map<String, Object>> list = new ArrayList<>(best.values());
        for (Map<String, Object> row : list) {
            com.fitness.stats.StatsController.addEst1rm(row);
        }
        return Result.ok(list);
    }

    @GetMapping("/users/{userId}/stats/muscle-distribution")
    public Result<List<Map<String, Object>>> muscle(@PathVariable Long userId,
                                                    @RequestParam(defaultValue = "30d") String range) {
        return Result.ok(statsMapper.muscleDistribution(userId, parseRange(range)));
    }

    @GetMapping("/exercises")
    public Result<List<Map<String, Object>>> exercises(@RequestParam(required = false) String keyword,
                                                       @RequestParam(required = false) String bodyPart,
                                                       @RequestParam(required = false) String equipment,
                                                       @RequestParam(defaultValue = "10") int limit) {
        String bp = blankToNull(bodyPart);
        String eq = blankToNull(equipment);
        List<String> terms = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            for (String t : keyword.trim().split("[\\s,，、/+]+")) {
                if (!t.isBlank()) {
                    terms.add(t.trim());
                }
            }
        }
        int max = Math.max(1, Math.min(limit, 20));
        List<Map<String, Object>> rows = exerciseMapper.searchForAgent(terms, bp, eq, 80);
        if (!terms.isEmpty()) {
            rows.sort((a, b) -> Integer.compare(matchScore(b, terms), matchScore(a, terms)));
        }
        return Result.ok(rows.size() > max ? rows.subList(0, max) : rows);
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    private static int matchScore(Map<String, Object> row, List<String> terms) {
        String name = String.valueOf(row.getOrDefault("name", "")).toLowerCase(Locale.ROOT);
        String nameEn = String.valueOf(row.getOrDefault("nameEn", "")).toLowerCase(Locale.ROOT);
        int score = 0;
        for (String term : terms) {
            String t = term.toLowerCase(Locale.ROOT);
            if (name.contains(t)) {
                score += 2;
            } else if (nameEn.contains(t)) {
                score += 1;
            }
        }
        return score;
    }

    @GetMapping("/users/{userId}/plans")
    public Result<List<TrainingPlan>> plans(@PathVariable Long userId) {
        return Result.ok(planService.list(userId));
    }

    @GetMapping("/users/{userId}/plans/{id}")
    public Result<Object> planDetail(@PathVariable Long userId, @PathVariable Long id) {
        return Result.ok(planService.detail(userId, id));
    }

    @PutMapping("/users/{userId}/plans/{id}")
    public Result<TrainingPlan> updatePlan(@PathVariable Long userId, @PathVariable Long id,
                                           @Valid @RequestBody PlanRequest req) {
        return Result.ok(planService.update(userId, id, req));
    }

    @PostMapping("/users/{userId}/plans/{id}/activate")
    public Result<TrainingPlan> activatePlan(@PathVariable Long userId, @PathVariable Long id) {
        return Result.ok(planService.activate(userId, id));
    }

    @GetMapping("/users/{userId}/metrics")
    public Result<List<BodyMetric>> metrics(@PathVariable Long userId) {
        return Result.ok(metricMapper.selectList(new LambdaQueryWrapper<BodyMetric>()
                .eq(BodyMetric::getUserId, userId)
                .orderByAsc(BodyMetric::getRecordDate)));
    }

    public record QuickLogSet(BigDecimal weightKg, Integer reps, BigDecimal rpe, Integer isWarmup) {
    }

    public record QuickLogExercise(Long exerciseId, List<QuickLogSet> sets) {
    }

    public record QuickLogRequest(String name, List<QuickLogExercise> exercises) {
    }

    /** 口述训练一次性落库：建 session → 写组 → 结束 */
    @PostMapping("/users/{userId}/workouts/quick-log")
    public Result<WorkoutSession> quickLog(@PathVariable Long userId, @RequestBody QuickLogRequest req) {
        if (req.exercises() == null || req.exercises().isEmpty()) {
            throw new BusinessException(400, "至少需要一个动作");
        }
        if (req.exercises().size() > 30) {
            throw new BusinessException(400, "单次训练最多记录 30 个动作");
        }
        String name = req.name() == null || req.name().isBlank() ? "训练" : req.name().trim();
        if (name.length() > 100) {
            throw new BusinessException(400, "训练名称过长");
        }
        WorkoutSession session = workoutService.create(userId, new CreateWorkoutRequest(name));
        try {
            int totalSets = 0;
            for (QuickLogExercise ex : req.exercises()) {
                if (ex.exerciseId() == null || ex.sets() == null) {
                    continue;
                }
                if (ex.sets().size() > 30) {
                    throw new BusinessException(400, "单个动作最多记录 30 组");
                }
                for (QuickLogSet st : ex.sets()) {
                    if (st.reps() == null || st.reps() <= 0) {
                        continue;
                    }
                    if (++totalSets > 200) {
                        throw new BusinessException(400, "单次训练组数过多");
                    }
                    workoutService.addSet(userId, session.getId(), new AddSetRequest(
                            ex.exerciseId(), st.reps(), st.weightKg(), st.rpe(),
                            st.isWarmup() == null ? 0 : st.isWarmup(), null));
                }
            }
            return Result.ok(workoutService.finish(userId, session.getId()));
        } catch (RuntimeException e) {
            try {
                workoutService.delete(userId, session.getId());
            } catch (RuntimeException ignored) {
            }
            throw e;
        }
    }

    @PostMapping("/users/{userId}/plans")
    public Result<TrainingPlan> createPlan(@PathVariable Long userId, @Valid @RequestBody PlanRequest req) {
        return Result.ok(planService.create(userId, req));
    }

    @GetMapping("/users/{userId}/diets/summary")
    public Result<DietDayVO> dietSummary(@PathVariable Long userId,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.ok(dietService.daySummary(userId, date));
    }

    @PostMapping("/users/{userId}/diets")
    public Result<DietRecord> addDiet(@PathVariable Long userId, @Valid @RequestBody AddDietRequest req) {
        return Result.ok(dietService.add(userId, req));
    }

    private LocalDateTime parseRange(String range) {
        if (range == null || range.isBlank() || "all".equals(range)) {
            return LocalDateTime.of(2000, 1, 1, 0, 0);
        }
        String r = range.endsWith("d") ? range.substring(0, range.length() - 1) : range;
        try {
            return LocalDateTime.now().minusDays(Integer.parseInt(r));
        } catch (NumberFormatException e) {
            return LocalDateTime.now().minusDays(30);
        }
    }
}
