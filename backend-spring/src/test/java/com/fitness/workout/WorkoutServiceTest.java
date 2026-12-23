package com.fitness.workout;

import com.fitness.common.BusinessException;
import com.fitness.exercise.ExerciseMapper;
import com.fitness.plan.PlanDayMapper;
import com.fitness.plan.PlanExerciseMapper;
import com.fitness.plan.TrainingPlanMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkoutServiceTest {

    @Mock
    WorkoutSessionMapper sessionMapper;
    @Mock
    WorkoutSetMapper setMapper;
    @Mock
    ExerciseMapper exerciseMapper;
    @Mock
    TrainingPlanMapper planMapper;
    @Mock
    PlanDayMapper planDayMapper;
    @Mock
    PlanExerciseMapper planExerciseMapper;

    @InjectMocks
    WorkoutService workoutService;

    private WorkoutSet set(int idx, double weight, int reps, int warmup) {
        WorkoutSet ws = new WorkoutSet();
        ws.setId((long) idx);
        ws.setSessionId(1L);
        ws.setExerciseId(10L);
        ws.setSetIndex(idx);
        ws.setWeightKg(BigDecimal.valueOf(weight));
        ws.setReps(reps);
        ws.setIsWarmup(warmup);
        return ws;
    }

    @Test
    void finishComputesVolumeExcludingWarmup() {
        WorkoutSession session = new WorkoutSession();
        session.setId(1L);
        session.setUserId(1L);
        session.setStartedAt(LocalDateTime.now().minusMinutes(30));
        session.setStatus("IN_PROGRESS");

        when(sessionMapper.selectById(1L)).thenReturn(session);
        when(setMapper.selectList(any())).thenReturn(List.of(
                set(1, 60, 10, 0),   // 600
                set(2, 60, 5, 1),    // 热身组不计入
                set(3, 20, 10, 0)    // 200
        ));

        WorkoutSession result = workoutService.finish(1L, 1L);

        assertEquals("FINISHED", result.getStatus());
        assertEquals(0, new BigDecimal("800").compareTo(result.getTotalVolume()));
        assertTrue(result.getDurationMin() >= 29 && result.getDurationMin() <= 31);
        verify(sessionMapper).updateById(any(WorkoutSession.class));
    }

    @Test
    void finishRejectsOtherUsersSession() {
        WorkoutSession session = new WorkoutSession();
        session.setId(1L);
        session.setUserId(2L);
        when(sessionMapper.selectById(1L)).thenReturn(session);

        BusinessException ex = assertThrows(BusinessException.class, () -> workoutService.finish(1L, 1L));
        assertEquals(403, ex.getCode());
    }

    @Test
    void addSetAppendsNextIndexPerExercise() {
        WorkoutSession session = new WorkoutSession();
        session.setId(1L);
        session.setUserId(1L);
        session.setStatus("IN_PROGRESS");
        when(sessionMapper.selectById(1L)).thenReturn(session);

        com.fitness.exercise.Exercise ex = new com.fitness.exercise.Exercise();
        ex.setId(10L);
        ex.setName("杠铃卧推");
        ex.setPrimaryMuscle("胸大肌");
        when(exerciseMapper.selectById(10L)).thenReturn(ex);
        when(setMapper.selectList(any())).thenReturn(List.of(set(1, 60, 10, 0), set(2, 60, 9, 0)));

        var vo = workoutService.addSet(1L, 1L,
                new com.fitness.workout.dto.AddSetRequest(10L, 8, BigDecimal.valueOf(62.5), null, 0, null));

        ArgumentCaptor<WorkoutSet> captor = ArgumentCaptor.forClass(WorkoutSet.class);
        verify(setMapper).insert(captor.capture());
        assertEquals(3, captor.getValue().getSetIndex());
        assertEquals(62.5, captor.getValue().getWeightKg().doubleValue());
        assertEquals("杠铃卧推", vo.exerciseName());
    }
}
