package com.fitness.workout;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface WorkoutSessionMapper extends BaseMapper<WorkoutSession> {

    /** 每个动作最近一次已完成训练中的正式组（用于"上次成绩"对照） */
    @Select("""
            <script>
            SELECT ws.exercise_id AS exerciseId, ws.weight_kg AS weightKg, ws.reps AS reps,
                   ws.rpe AS rpe, ws.set_index AS setIndex,
                   DATE_FORMAT(s.started_at, '%Y-%m-%d') AS date
            FROM workout_set ws
            JOIN workout_session s ON ws.session_id = s.id
            WHERE s.user_id = #{userId} AND s.status = 'FINISHED' AND ws.is_warmup = 0
              AND ws.exercise_id IN
              <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
              AND s.id = (
                SELECT MAX(s2.id) FROM workout_session s2
                JOIN workout_set ws2 ON ws2.session_id = s2.id
                WHERE s2.user_id = #{userId} AND s2.status = 'FINISHED' AND ws2.is_warmup = 0
                  AND ws2.exercise_id = ws.exercise_id
              )
            ORDER BY ws.exercise_id, ws.set_index
            </script>
            """)
    List<Map<String, Object>> lastSets(@Param("userId") Long userId, @Param("ids") List<Long> ids);
}
