package com.fitness.diet;

import com.fitness.common.PageVO;
import com.fitness.common.Result;
import com.fitness.diet.dto.AddDietRequest;
import com.fitness.diet.dto.DietDayVO;
import com.fitness.diet.dto.FoodRequest;
import com.fitness.security.UserContext;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class DietController {

    private final DietService dietService;

    public DietController(DietService dietService) {
        this.dietService = dietService;
    }

    @GetMapping("/foods")
    public Result<PageVO<Food>> foods(@RequestParam(required = false) String keyword,
                                      @RequestParam(defaultValue = "1") long page,
                                      @RequestParam(defaultValue = "20") long size) {
        return Result.ok(dietService.foods(UserContext.userId(), keyword, page, size));
    }

    @PostMapping("/foods")
    public Result<Food> createFood(@Valid @RequestBody FoodRequest req) {
        return Result.ok(dietService.createFood(UserContext.userId(), req));
    }

    @GetMapping("/diets")
    public Result<List<DietRecord>> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.ok(dietService.list(UserContext.userId(), date));
    }

    @PostMapping("/diets")
    public Result<DietRecord> add(@Valid @RequestBody AddDietRequest req) {
        return Result.ok(dietService.add(UserContext.userId(), req));
    }

    @DeleteMapping("/diets/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        dietService.delete(UserContext.userId(), id);
        return Result.ok();
    }

    @GetMapping("/diets/summary")
    public Result<DietDayVO> summary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.ok(dietService.daySummary(UserContext.userId(), date));
    }
}
