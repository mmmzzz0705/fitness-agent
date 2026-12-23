package com.fitness.internal;

import com.fitness.common.Result;
import com.fitness.diet.DietRecord;
import com.fitness.diet.DietService;
import com.fitness.diet.dto.AddDietRequest;
import com.fitness.diet.dto.DietDayVO;
import com.fitness.exercise.ExerciseMapper;
import com.fitness.plan.PlanService;
import com.fitness.plan.TrainingPlan;
import com.fitness.plan.dto.PlanRequest;
import com.fitness.profile.ProfileService;
import com.fitness.profile.UserProfile;
import com.fitness.profile.dto.ProfileRequest;
import com.fitness.stats.StatsMapper;
import com.fitness.workout.WorkoutService;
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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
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

    public InternalController(WorkoutService workoutService, StatsMapper statsMapper,
                              ExerciseMapper exerciseMapper, DietService dietService,
                              PlanService planService, ProfileService profileService) {
        this.workoutService = workoutService;
        this.statsMapper = statsMapper;
        this.exerciseMapper = exerciseMapper;
        this.dietService = dietService;
        this.planService = planService;
        this.profileService = profileService;
    }

    @GetMapping("/users/{userId}/profile")
    public Result<UserProfile> getProfile(@PathVariable Long userId) {
        return Result.ok(profileService.get(userId));
    }

    @PutMapping("/users/{userId}/profile")
    public Result<UserProfile> updateProfile(@PathVariable Long userId, @RequestBody ProfileRequest req) {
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
                                                       @RequestParam(defaultValue = "10") int limit) {
        String kw = (keyword == null || keyword.isBlank()) ? null : keyword.trim();
        List<Map<String, Object>> rows = exerciseMapper.pickerRows(null, kw);
        int max = Math.max(1, Math.min(limit, 30));
        return Result.ok(rows.size() > max ? rows.subList(0, max) : rows);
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
