package com.fitness.workout;

import com.fitness.common.PageVO;
import com.fitness.common.Result;
import com.fitness.security.UserContext;
import com.fitness.workout.dto.AddSetRequest;
import com.fitness.workout.dto.CreateWorkoutRequest;
import com.fitness.workout.dto.FromPlanRequest;
import com.fitness.workout.dto.SetVO;
import com.fitness.workout.dto.UpdateSetRequest;
import com.fitness.workout.dto.UpdateWorkoutRequest;
import com.fitness.workout.dto.WorkoutDetailVO;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/workouts")
public class WorkoutController {

    private final WorkoutService workoutService;

    public WorkoutController(WorkoutService workoutService) {
        this.workoutService = workoutService;
    }

    @PostMapping
    public Result<WorkoutSession> create(@Valid @RequestBody(required = false) CreateWorkoutRequest req) {
        return Result.ok(workoutService.create(UserContext.userId(),
                req == null ? new CreateWorkoutRequest(null) : req));
    }

    @PostMapping("/from-plan")
    public Result<WorkoutSession> fromPlan(@RequestBody FromPlanRequest req) {
        return Result.ok(workoutService.createFromPlan(UserContext.userId(), req.planId(), req.dayId()));
    }

    @GetMapping("/last-sets")
    public Result<List<Map<String, Object>>> lastSets(@RequestParam String exerciseIds) {
        List<Long> ids = Arrays.stream(exerciseIds.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Long::valueOf)
                .collect(Collectors.toList());
        return Result.ok(workoutService.lastSets(UserContext.userId(), ids));
    }

    @GetMapping
    public Result<PageVO<WorkoutSession>> page(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return Result.ok(workoutService.page(UserContext.userId(), from, to, page, size));
    }

    @GetMapping("/{id}")
    public Result<WorkoutDetailVO> detail(@PathVariable Long id) {
        return Result.ok(workoutService.detail(UserContext.userId(), id));
    }

    @PutMapping("/{id}")
    public Result<WorkoutSession> update(@PathVariable Long id, @Valid @RequestBody UpdateWorkoutRequest req) {
        return Result.ok(workoutService.update(UserContext.userId(), id, req));
    }

    @PostMapping("/{id}/finish")
    public Result<WorkoutSession> finish(@PathVariable Long id) {
        return Result.ok(workoutService.finish(UserContext.userId(), id));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        workoutService.delete(UserContext.userId(), id);
        return Result.ok();
    }

    @PostMapping("/{id}/sets")
    public Result<SetVO> addSet(@PathVariable Long id, @Valid @RequestBody AddSetRequest req) {
        return Result.ok(workoutService.addSet(UserContext.userId(), id, req));
    }

    @PutMapping("/{id}/sets/{setId}")
    public Result<SetVO> updateSet(@PathVariable Long id, @PathVariable Long setId,
                                   @Valid @RequestBody UpdateSetRequest req) {
        return Result.ok(workoutService.updateSet(UserContext.userId(), id, setId, req));
    }

    @DeleteMapping("/{id}/sets/{setId}")
    public Result<Void> deleteSet(@PathVariable Long id, @PathVariable Long setId) {
        workoutService.deleteSet(UserContext.userId(), id, setId);
        return Result.ok();
    }
}
