package com.fitness.plan;

import com.fitness.common.Result;
import com.fitness.plan.dto.PlanDetailVO;
import com.fitness.plan.dto.PlanRequest;
import com.fitness.security.UserContext;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/plans")
public class PlanController {

    private final PlanService planService;

    public PlanController(PlanService planService) {
        this.planService = planService;
    }

    @GetMapping
    public Result<List<TrainingPlan>> list() {
        return Result.ok(planService.list(UserContext.userId()));
    }

    @PostMapping
    public Result<TrainingPlan> create(@Valid @RequestBody PlanRequest req) {
        return Result.ok(planService.create(UserContext.userId(), req));
    }

    @GetMapping("/{id}")
    public Result<PlanDetailVO> detail(@PathVariable Long id) {
        return Result.ok(planService.detail(UserContext.userId(), id));
    }

    @PutMapping("/{id}")
    public Result<TrainingPlan> update(@PathVariable Long id, @Valid @RequestBody PlanRequest req) {
        return Result.ok(planService.update(UserContext.userId(), id, req));
    }

    @PostMapping("/{id}/activate")
    public Result<TrainingPlan> activate(@PathVariable Long id) {
        return Result.ok(planService.activate(UserContext.userId(), id));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        planService.delete(UserContext.userId(), id);
        return Result.ok();
    }
}
