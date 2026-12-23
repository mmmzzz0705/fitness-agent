package com.fitness.workout;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fitness.common.BusinessException;
import com.fitness.common.PageVO;
import com.fitness.exercise.Exercise;
import com.fitness.exercise.ExerciseMapper;
import com.fitness.plan.PlanDay;
import com.fitness.plan.PlanDayMapper;
import com.fitness.plan.PlanExercise;
import com.fitness.plan.PlanExerciseMapper;
import com.fitness.plan.TrainingPlan;
import com.fitness.plan.TrainingPlanMapper;
import com.fitness.workout.dto.AddSetRequest;
import com.fitness.workout.dto.CreateWorkoutRequest;
import com.fitness.workout.dto.PlanDayTargetsVO;
import com.fitness.workout.dto.PlanTargetVO;
import com.fitness.workout.dto.SetVO;
import com.fitness.workout.dto.UpdateSetRequest;
import com.fitness.workout.dto.UpdateWorkoutRequest;
import com.fitness.workout.dto.WorkoutDetailVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class WorkoutService {

    private final WorkoutSessionMapper sessionMapper;
    private final WorkoutSetMapper setMapper;
    private final ExerciseMapper exerciseMapper;
    private final TrainingPlanMapper planMapper;
    private final PlanDayMapper planDayMapper;
    private final PlanExerciseMapper planExerciseMapper;

    public WorkoutService(WorkoutSessionMapper sessionMapper, WorkoutSetMapper setMapper,
                          ExerciseMapper exerciseMapper, TrainingPlanMapper planMapper,
                          PlanDayMapper planDayMapper, PlanExerciseMapper planExerciseMapper) {
        this.sessionMapper = sessionMapper;
        this.setMapper = setMapper;
        this.exerciseMapper = exerciseMapper;
        this.planMapper = planMapper;
        this.planDayMapper = planDayMapper;
        this.planExerciseMapper = planExerciseMapper;
    }

    public WorkoutSession create(Long userId, CreateWorkoutRequest req) {
        WorkoutSession s = new WorkoutSession();
        s.setUserId(userId);
        s.setName(req.name() == null || req.name().isBlank() ? "训练" : req.name());
        s.setStartedAt(LocalDateTime.now());
        s.setStatus("IN_PROGRESS");
        sessionMapper.insert(s);
        return s;
    }

    public PageVO<WorkoutSession> page(Long userId, LocalDate from, LocalDate to, long page, long size) {
        long safePage = Math.max(1, page);
        long safeSize = Math.max(1, Math.min(size, 100));
        LambdaQueryWrapper<WorkoutSession> qw = new LambdaQueryWrapper<>();
        qw.eq(WorkoutSession::getUserId, userId);
        if (from != null) {
            qw.ge(WorkoutSession::getStartedAt, from.atStartOfDay());
        }
        if (to != null) {
            qw.lt(WorkoutSession::getStartedAt, to.plusDays(1).atStartOfDay());
        }
        qw.orderByDesc(WorkoutSession::getStartedAt);
        Page<WorkoutSession> p = sessionMapper.selectPage(new Page<>(safePage, safeSize), qw);
        return new PageVO<>(p.getRecords(), p.getTotal(), safePage, safeSize);
    }

    public WorkoutDetailVO detail(Long userId, Long id) {
        WorkoutSession s = requireSession(userId, id);
        List<WorkoutSet> sets = setMapper.selectList(new LambdaQueryWrapper<WorkoutSet>()
                .eq(WorkoutSet::getSessionId, id)
                .orderByAsc(WorkoutSet::getId));
        Map<Long, Exercise> exMap = loadExercises(sets);
        List<SetVO> vos = sets.stream()
                .map(ws -> toVO(ws, exMap.get(ws.getExerciseId())))
                .collect(Collectors.toList());
        return new WorkoutDetailVO(s, vos, loadPlanDay(s.getPlanDayId()));
    }

    /** 按计划某一天开始训练：创建 session 并关联 plan_day_id，前端据 planDay 预填目标动作 */
    public WorkoutSession createFromPlan(Long userId, Long planId, Long dayId) {
        TrainingPlan plan = planMapper.selectById(planId);
        if (plan == null) {
            throw new BusinessException(404, "计划不存在");
        }
        if (!userId.equals(plan.getUserId())) {
            throw new BusinessException(403, "无权访问该计划");
        }
        PlanDay day = planDayMapper.selectById(dayId);
        if (day == null || !planId.equals(day.getPlanId())) {
            throw new BusinessException(404, "计划中的这一天不存在");
        }
        WorkoutSession s = new WorkoutSession();
        s.setUserId(userId);
        String title = day.getTitle() == null || day.getTitle().isBlank() ? "训练" : day.getTitle();
        s.setName(plan.getName() + " · " + title);
        s.setPlanDayId(day.getId());
        s.setStartedAt(LocalDateTime.now());
        s.setStatus("IN_PROGRESS");
        sessionMapper.insert(s);
        return s;
    }

    /** 各动作最近一次训练的成绩 */
    public List<Map<String, Object>> lastSets(Long userId, List<Long> exerciseIds) {
        if (exerciseIds == null || exerciseIds.isEmpty()) {
            return List.of();
        }
        return sessionMapper.lastSets(userId, exerciseIds);
    }

    private PlanDayTargetsVO loadPlanDay(Long planDayId) {
        if (planDayId == null) {
            return null;
        }
        PlanDay day = planDayMapper.selectById(planDayId);
        if (day == null) {
            return null;
        }
        List<PlanExercise> list = planExerciseMapper.selectList(new LambdaQueryWrapper<PlanExercise>()
                .eq(PlanExercise::getPlanDayId, planDayId)
                .orderByAsc(PlanExercise::getSortOrder));
        List<Long> ids = list.stream().map(PlanExercise::getExerciseId).distinct().collect(Collectors.toList());
        Map<Long, Exercise> exMap = ids.isEmpty() ? Map.of()
                : exerciseMapper.selectBatchIds(ids).stream().collect(Collectors.toMap(Exercise::getId, Function.identity()));
        List<PlanTargetVO> targets = list.stream().map(pe -> {
            Exercise ex = exMap.get(pe.getExerciseId());
            return new PlanTargetVO(pe.getExerciseId(),
                    ex == null ? null : ex.getName(),
                    ex == null ? null : ex.getPrimaryMuscle(),
                    pe.getTargetSets(), pe.getTargetReps(), pe.getTargetWeight());
        }).collect(Collectors.toList());
        return new PlanDayTargetsVO(day.getTitle(), targets);
    }

    public WorkoutSession update(Long userId, Long id, UpdateWorkoutRequest req) {
        WorkoutSession s = requireSession(userId, id);
        if (req.name() != null && !req.name().isBlank()) {
            s.setName(req.name());
        }
        if (req.notes() != null) {
            s.setNotes(req.notes());
        }
        sessionMapper.updateById(s);
        return s;
    }

    @Transactional
    public WorkoutSession finish(Long userId, Long id) {
        WorkoutSession s = requireSession(userId, id);
        List<WorkoutSet> sets = setMapper.selectList(
                new LambdaQueryWrapper<WorkoutSet>().eq(WorkoutSet::getSessionId, id));
        BigDecimal volume = sets.stream()
                .filter(ws -> ws.getIsWarmup() == null || ws.getIsWarmup() == 0)
                .map(ws -> {
                    BigDecimal w = ws.getWeightKg() == null ? BigDecimal.ZERO : ws.getWeightKg();
                    int reps = ws.getReps() == null ? 0 : ws.getReps();
                    return w.multiply(BigDecimal.valueOf(reps));
                })
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        LocalDateTime now = LocalDateTime.now();
        s.setFinishedAt(now);
        s.setDurationMin((int) Math.max(0, Duration.between(s.getStartedAt(), now).toMinutes()));
        s.setTotalVolume(volume);
        s.setStatus("FINISHED");
        sessionMapper.updateById(s);
        return s;
    }

    @Transactional
    public void delete(Long userId, Long id) {
        requireSession(userId, id);
        setMapper.delete(new LambdaQueryWrapper<WorkoutSet>().eq(WorkoutSet::getSessionId, id));
        sessionMapper.deleteById(id);
    }

    public SetVO addSet(Long userId, Long sessionId, AddSetRequest req) {
        WorkoutSession s = requireSession(userId, sessionId);
        if (!"IN_PROGRESS".equals(s.getStatus())) {
            throw new BusinessException(400, "训练已结束，不能再添加组");
        }
        Exercise ex = exerciseMapper.selectById(req.exerciseId());
        if (ex == null) {
            throw new BusinessException(404, "动作不存在");
        }
        if (ex.getIsCustom() != null && ex.getIsCustom() == 1 && !userId.equals(ex.getCreatedBy())) {
            throw new BusinessException(403, "无权使用该动作");
        }
        int maxIndex = setMapper.selectList(new LambdaQueryWrapper<WorkoutSet>()
                        .eq(WorkoutSet::getSessionId, sessionId)
                        .eq(WorkoutSet::getExerciseId, req.exerciseId()))
                .stream()
                .map(WorkoutSet::getSetIndex)
                .filter(i -> i != null)
                .max(Integer::compareTo)
                .orElse(0);

        WorkoutSet ws = new WorkoutSet();
        ws.setSessionId(sessionId);
        ws.setExerciseId(req.exerciseId());
        ws.setSetIndex(maxIndex + 1);
        ws.setWeightKg(req.weightKg() == null ? BigDecimal.ZERO : req.weightKg());
        ws.setReps(req.reps());
        ws.setRpe(req.rpe());
        ws.setIsWarmup(req.isWarmup() == null ? 0 : req.isWarmup());
        ws.setRestSec(req.restSec());
        ws.setCompleted(1);
        setMapper.insert(ws);
        return toVO(ws, ex);
    }

    public SetVO updateSet(Long userId, Long sessionId, Long setId, UpdateSetRequest req) {
        WorkoutSession s = requireSession(userId, sessionId);
        if (!"IN_PROGRESS".equals(s.getStatus())) {
            throw new BusinessException(400, "训练已结束，不能修改组");
        }
        WorkoutSet ws = setMapper.selectById(setId);
        if (ws == null || !sessionId.equals(ws.getSessionId())) {
            throw new BusinessException(404, "组记录不存在");
        }
        ws.setReps(req.reps());
        if (req.weightKg() != null) {
            ws.setWeightKg(req.weightKg());
        }
        ws.setRpe(req.rpe());
        if (req.isWarmup() != null) {
            ws.setIsWarmup(req.isWarmup());
        }
        ws.setRestSec(req.restSec());
        setMapper.updateById(ws);
        Exercise ex = exerciseMapper.selectById(ws.getExerciseId());
        return toVO(ws, ex);
    }

    public void deleteSet(Long userId, Long sessionId, Long setId) {
        WorkoutSession s = requireSession(userId, sessionId);
        if (!"IN_PROGRESS".equals(s.getStatus())) {
            throw new BusinessException(400, "训练已结束，不能删除组");
        }
        WorkoutSet ws = setMapper.selectById(setId);
        if (ws == null || !sessionId.equals(ws.getSessionId())) {
            throw new BusinessException(404, "组记录不存在");
        }
        setMapper.deleteById(setId);
    }

    private WorkoutSession requireSession(Long userId, Long id) {
        WorkoutSession s = sessionMapper.selectById(id);
        if (s == null) {
            throw new BusinessException(404, "训练记录不存在");
        }
        if (!userId.equals(s.getUserId())) {
            throw new BusinessException(403, "无权访问该训练记录");
        }
        return s;
    }

    private Map<Long, Exercise> loadExercises(List<WorkoutSet> sets) {
        List<Long> ids = sets.stream().map(WorkoutSet::getExerciseId).distinct().collect(Collectors.toList());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return exerciseMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(Exercise::getId, Function.identity()));
    }

    private SetVO toVO(WorkoutSet ws, Exercise ex) {
        return new SetVO(
                ws.getId(),
                ws.getExerciseId(),
                ex == null ? null : ex.getName(),
                ex == null ? null : ex.getPrimaryMuscle(),
                ws.getSetIndex(),
                ws.getWeightKg(),
                ws.getReps(),
                ws.getRpe(),
                ws.getIsWarmup(),
                ws.getRestSec()
        );
    }
}
