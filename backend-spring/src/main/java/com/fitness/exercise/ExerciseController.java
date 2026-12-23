package com.fitness.exercise;

import com.fitness.common.PageVO;
import com.fitness.common.Result;
import com.fitness.exercise.dto.ExerciseRequest;
import com.fitness.security.UserContext;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/exercises")
public class ExerciseController {

    private final ExerciseService exerciseService;

    public ExerciseController(ExerciseService exerciseService) {
        this.exerciseService = exerciseService;
    }

    @GetMapping
    public Result<PageVO<Exercise>> page(@RequestParam(required = false) String bodyPart,
                                         @RequestParam(required = false) String subMuscle,
                                         @RequestParam(required = false) String equipment,
                                         @RequestParam(required = false) String equipmentGroup,
                                         @RequestParam(required = false) String keyword,
                                         @RequestParam(defaultValue = "1") long page,
                                         @RequestParam(defaultValue = "20") long size) {
        return Result.ok(exerciseService.page(UserContext.userId(), bodyPart, subMuscle, equipment,
                equipmentGroup, keyword, page, size));
    }

    @GetMapping("/picker")
    public Result<java.util.List<java.util.Map<String, Object>>> picker(
            @RequestParam(required = false) String keyword) {
        return Result.ok(exerciseService.picker(UserContext.userId(), keyword));
    }

    /** 训练中「更换动作」推荐：同子肌群/同器械优先 */
    @GetMapping("/{id}/alternatives")
    public Result<java.util.List<java.util.Map<String, Object>>> alternatives(
            @PathVariable Long id,
            @RequestParam(defaultValue = "12") int limit) {
        return Result.ok(exerciseService.alternatives(UserContext.userId(), id, limit));
    }

    @GetMapping("/{id}")
    public Result<Exercise> get(@PathVariable Long id) {
        return Result.ok(exerciseService.get(UserContext.userId(), id));
    }

    @PostMapping
    public Result<Exercise> create(@Valid @RequestBody ExerciseRequest req) {
        return Result.ok(exerciseService.create(UserContext.userId(), req));
    }

    @PutMapping("/{id}")
    public Result<Exercise> update(@PathVariable Long id, @Valid @RequestBody ExerciseRequest req) {
        return Result.ok(exerciseService.update(UserContext.userId(), id, req));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        exerciseService.delete(UserContext.userId(), id);
        return Result.ok();
    }
}
