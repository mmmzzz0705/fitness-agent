package com.fitness.plan;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fitness.common.BusinessException;
import com.fitness.exercise.Exercise;
import com.fitness.exercise.ExerciseMapper;
import com.fitness.plan.dto.PlanDayRequest;
import com.fitness.plan.dto.PlanDayVO;
import com.fitness.plan.dto.PlanDetailVO;
import com.fitness.plan.dto.PlanExerciseRequest;
import com.fitness.plan.dto.PlanExerciseVO;
import com.fitness.plan.dto.PlanRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class PlanService {

    private final TrainingPlanMapper planMapper;
    private final PlanDayMapper dayMapper;
    private final PlanExerciseMapper planExerciseMapper;
    private final ExerciseMapper exerciseMapper;

    public PlanService(TrainingPlanMapper planMapper, PlanDayMapper dayMapper,
                       PlanExerciseMapper planExerciseMapper, ExerciseMapper exerciseMapper) {
        this.planMapper = planMapper;
        this.dayMapper = dayMapper;
        this.planExerciseMapper = planExerciseMapper;
        this.exerciseMapper = exerciseMapper;
    }

    public List<TrainingPlan> list(Long userId) {
        return planMapper.selectList(new LambdaQueryWrapper<TrainingPlan>()
                .eq(TrainingPlan::getUserId, userId)
                .orderByDesc(TrainingPlan::getId));
    }

    @Transactional
    public TrainingPlan create(Long userId, PlanRequest req) {
        TrainingPlan p = new TrainingPlan();
        applyPlan(p, req);
        p.setUserId(userId);
        p.setStatus("DRAFT");
        p.setCreatedByAgent(0);
        planMapper.insert(p);
        saveDays(p.getId(), req.days(), userId);
        return p;
    }

    @Transactional
    public TrainingPlan update(Long userId, Long id, PlanRequest req) {
        TrainingPlan p = requireOwned(userId, id);
        applyPlan(p, req);
        planMapper.updateById(p);
        deleteDays(id);
        saveDays(id, req.days(), userId);
        return p;
    }

    public PlanDetailVO detail(Long userId, Long id) {
        TrainingPlan p = requireOwned(userId, id);
        List<PlanDay> days = dayMapper.selectList(new LambdaQueryWrapper<PlanDay>()
                .eq(PlanDay::getPlanId, id)
                .orderByAsc(PlanDay::getDayIndex));
        List<Long> dayIds = days.stream().map(PlanDay::getId).collect(Collectors.toList());
        List<PlanExercise> allExercises = dayIds.isEmpty() ? List.of()
                : planExerciseMapper.selectList(new LambdaQueryWrapper<PlanExercise>()
                        .in(PlanExercise::getPlanDayId, dayIds)
                        .orderByAsc(PlanExercise::getSortOrder));
        List<Long> exIds = allExercises.stream().map(PlanExercise::getExerciseId).distinct().collect(Collectors.toList());
        Map<Long, Exercise> exMap = exIds.isEmpty() ? Map.of()
                : exerciseMapper.selectBatchIds(exIds).stream()
                        .collect(Collectors.toMap(Exercise::getId, Function.identity()));

        List<PlanDayVO> dayVOs = new ArrayList<>();
        for (PlanDay d : days) {
            List<PlanExerciseVO> exVOs = allExercises.stream()
                    .filter(e -> d.getId().equals(e.getPlanDayId()))
                    .map(e -> {
                        Exercise ex = exMap.get(e.getExerciseId());
                        return new PlanExerciseVO(
                                e.getId(), e.getExerciseId(),
                                ex == null ? null : ex.getName(),
                                ex == null ? null : ex.getPrimaryMuscle(),
                                e.getSortOrder(), e.getTargetSets(), e.getTargetReps(),
                                e.getTargetWeight(), e.getRestSec(), e.getNotes());
                    })
                    .collect(Collectors.toList());
            dayVOs.add(new PlanDayVO(d.getId(), d.getDayIndex(), d.getDayOfWeek(), d.getTitle(),
                    d.getIsRest() != null && d.getIsRest() == 1, d.getNotes(), exVOs));
        }
        return new PlanDetailVO(p, dayVOs);
    }

    @Transactional
    public TrainingPlan activate(Long userId, Long id) {
        TrainingPlan p = requireOwned(userId, id);
        List<TrainingPlan> active = planMapper.selectList(new LambdaQueryWrapper<TrainingPlan>()
                .eq(TrainingPlan::getUserId, userId)
                .eq(TrainingPlan::getStatus, "ACTIVE"));
        for (TrainingPlan other : active) {
            other.setStatus("ARCHIVED");
            planMapper.updateById(other);
        }
        p.setStatus("ACTIVE");
        planMapper.updateById(p);
        return p;
    }

    @Transactional
    public void delete(Long userId, Long id) {
        requireOwned(userId, id);
        deleteDays(id);
        planMapper.deleteById(id);
    }

    private void deleteDays(Long planId) {
        List<PlanDay> days = dayMapper.selectList(new LambdaQueryWrapper<PlanDay>().eq(PlanDay::getPlanId, planId));
        if (!days.isEmpty()) {
            List<Long> dayIds = days.stream().map(PlanDay::getId).collect(Collectors.toList());
            planExerciseMapper.delete(new LambdaQueryWrapper<PlanExercise>().in(PlanExercise::getPlanDayId, dayIds));
            dayMapper.delete(new LambdaQueryWrapper<PlanDay>().eq(PlanDay::getPlanId, planId));
        }
    }

    private void saveDays(Long planId, List<PlanDayRequest> days, Long userId) {
        if (days == null || days.isEmpty()) {
            return;
        }
        // 校验动作 id 真实存在且对当前用户可见，避免 Agent 编造 id 或引用他人自定义动作
        List<Long> allIds = days.stream()
                .filter(d -> d.exercises() != null)
                .flatMap(d -> d.exercises().stream())
                .map(PlanExerciseRequest::exerciseId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (!allIds.isEmpty()) {
            List<Exercise> foundList = exerciseMapper.selectBatchIds(allIds);
            if (foundList.size() != allIds.size()) {
                throw new BusinessException(400, "计划中包含不存在的动作 id，请先通过动作搜索确认");
            }
            for (Exercise ex : foundList) {
                if (ex.getIsCustom() != null && ex.getIsCustom() == 1 && !userId.equals(ex.getCreatedBy())) {
                    throw new BusinessException(403, "计划中包含无权使用的自定义动作");
                }
            }
        }
        int idx = 0;
        for (PlanDayRequest d : days) {
            idx++;
            PlanDay day = new PlanDay();
            day.setPlanId(planId);
            day.setDayIndex(d.dayIndex() == null ? idx : d.dayIndex());
            day.setDayOfWeek(d.dayOfWeek());
            day.setTitle(d.title());
            day.setIsRest(Boolean.TRUE.equals(d.isRest()) ? 1 : 0);
            day.setNotes(d.notes());
            dayMapper.insert(day);

            List<PlanExerciseRequest> exercises = d.exercises() == null ? List.of() : d.exercises();
            int order = 0;
            for (PlanExerciseRequest er : exercises) {
                if (er.exerciseId() == null) {
                    continue;
                }
                order++;
                PlanExercise pe = new PlanExercise();
                pe.setPlanDayId(day.getId());
                pe.setExerciseId(er.exerciseId());
                pe.setSortOrder(order);
                pe.setTargetSets(er.targetSets() == null ? 3 : er.targetSets());
                pe.setTargetReps(er.targetReps());
                pe.setTargetWeight(er.targetWeight());
                pe.setRestSec(er.restSec());
                pe.setNotes(er.notes());
                planExerciseMapper.insert(pe);
            }
        }
    }

    private void applyPlan(TrainingPlan p, PlanRequest req) {
        p.setName(req.name());
        p.setGoal(req.goal());
        p.setWeeks(req.weeks());
        p.setStartDate(req.startDate());
        p.setEndDate(req.endDate());
        p.setDescription(req.description());
    }

    private TrainingPlan requireOwned(Long userId, Long id) {
        TrainingPlan p = planMapper.selectById(id);
        if (p == null) {
            throw new BusinessException(404, "计划不存在");
        }
        if (!userId.equals(p.getUserId())) {
            throw new BusinessException(403, "无权访问该计划");
        }
        return p;
    }
}
