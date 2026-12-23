package com.fitness.diet;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fitness.common.BusinessException;
import com.fitness.common.PageVO;
import com.fitness.diet.dto.AddDietRequest;
import com.fitness.diet.dto.DietDayVO;
import com.fitness.diet.dto.FoodRequest;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class DietService {

    private static final List<String> MEALS = List.of("BREAKFAST", "LUNCH", "DINNER", "SNACK");

    private final FoodMapper foodMapper;
    private final DietRecordMapper dietMapper;

    public DietService(FoodMapper foodMapper, DietRecordMapper dietMapper) {
        this.foodMapper = foodMapper;
        this.dietMapper = dietMapper;
    }

    public PageVO<Food> foods(Long userId, String keyword, long page, long size) {
        long safePage = Math.max(1, page);
        long safeSize = Math.max(1, Math.min(size, 100));
        LambdaQueryWrapper<Food> qw = new LambdaQueryWrapper<>();
        qw.and(w -> w.isNull(Food::getCreatedBy).or().eq(Food::getCreatedBy, userId));
        if (keyword != null && !keyword.isBlank()) {
            qw.like(Food::getName, keyword.trim());
        }
        qw.orderByAsc(Food::getName);
        Page<Food> p = foodMapper.selectPage(new Page<>(safePage, safeSize), qw);
        return new PageVO<>(p.getRecords(), p.getTotal(), safePage, safeSize);
    }

    public Food createFood(Long userId, FoodRequest req) {
        Food f = new Food();
        f.setName(req.name());
        f.setBrand(req.brand());
        f.setServingUnit(req.servingUnit() == null ? "100g" : req.servingUnit());
        f.setServingSizeG(req.servingSizeG() == null ? BigDecimal.valueOf(100) : req.servingSizeG());
        f.setCalories(req.calories());
        f.setProteinG(req.proteinG() == null ? BigDecimal.ZERO : req.proteinG());
        f.setCarbsG(req.carbsG() == null ? BigDecimal.ZERO : req.carbsG());
        f.setFatG(req.fatG() == null ? BigDecimal.ZERO : req.fatG());
        f.setCreatedBy(userId);
        foodMapper.insert(f);
        return f;
    }

    public List<DietRecord> list(Long userId, LocalDate date) {
        LocalDate d = date == null ? LocalDate.now() : date;
        return dietMapper.selectList(new LambdaQueryWrapper<DietRecord>()
                .eq(DietRecord::getUserId, userId)
                .eq(DietRecord::getRecordDate, d)
                .orderByAsc(DietRecord::getId));
    }

    public DietRecord add(Long userId, AddDietRequest req) {
        LocalDate date = req.recordDate() == null ? LocalDate.now() : req.recordDate();
        DietRecord r = new DietRecord();
        r.setUserId(userId);
        r.setRecordDate(date);
        r.setMealType(req.mealType());
        r.setAmount(req.amount());
        if (req.foodId() != null) {
            Food f = foodMapper.selectById(req.foodId());
            if (f == null) {
                throw new BusinessException(404, "食物不存在");
            }
            if (f.getCreatedBy() != null && !f.getCreatedBy().equals(userId)) {
                throw new BusinessException(403, "无权使用该食物");
            }
            r.setFoodId(f.getId());
            r.setFoodName(f.getName());
            r.setCalories(scale(f.getCalories(), req.amount()));
            r.setProteinG(scale(f.getProteinG(), req.amount()));
            r.setCarbsG(scale(f.getCarbsG(), req.amount()));
            r.setFatG(scale(f.getFatG(), req.amount()));
        } else {
            r.setFoodName(req.foodName() == null || req.foodName().isBlank() ? "自定义食物" : req.foodName());
            r.setCalories(req.calories() == null ? BigDecimal.ZERO : req.calories());
            r.setProteinG(req.proteinG() == null ? BigDecimal.ZERO : req.proteinG());
            r.setCarbsG(req.carbsG() == null ? BigDecimal.ZERO : req.carbsG());
            r.setFatG(req.fatG() == null ? BigDecimal.ZERO : req.fatG());
        }
        dietMapper.insert(r);
        return r;
    }

    public void delete(Long userId, Long id) {
        DietRecord r = dietMapper.selectById(id);
        if (r == null) {
            throw new BusinessException(404, "记录不存在");
        }
        if (!userId.equals(r.getUserId())) {
            throw new BusinessException(403, "无权删除该记录");
        }
        dietMapper.deleteById(id);
    }

    public DietDayVO daySummary(Long userId, LocalDate date) {
        LocalDate d = date == null ? LocalDate.now() : date;
        List<DietRecord> records = list(userId, d);
        Map<String, List<DietRecord>> meals = new LinkedHashMap<>();
        for (String m : MEALS) {
            meals.put(m, new ArrayList<>());
        }
        for (DietRecord r : records) {
            meals.computeIfAbsent(r.getMealType(), k -> new ArrayList<>()).add(r);
        }
        BigDecimal calories = BigDecimal.ZERO;
        BigDecimal protein = BigDecimal.ZERO;
        BigDecimal carbs = BigDecimal.ZERO;
        BigDecimal fat = BigDecimal.ZERO;
        for (DietRecord r : records) {
            calories = calories.add(nz(r.getCalories()));
            protein = protein.add(nz(r.getProteinG()));
            carbs = carbs.add(nz(r.getCarbsG()));
            fat = fat.add(nz(r.getFatG()));
        }
        return new DietDayVO(d, calories, protein, carbs, fat, meals);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static BigDecimal scale(BigDecimal perUnit, BigDecimal amount) {
        return nz(perUnit).multiply(amount == null ? BigDecimal.ONE : amount).setScale(1, RoundingMode.HALF_UP);
    }
}
