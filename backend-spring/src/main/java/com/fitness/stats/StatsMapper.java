package com.fitness.stats;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface StatsMapper {

    @Select("""
            SELECT COUNT(*) AS workoutCount,
                   COALESCE(SUM(total_volume), 0) AS totalVolume,
                   COALESCE(SUM(duration_min), 0) AS totalDurationMin
            FROM workout_session
            WHERE user_id = #{userId} AND status = 'FINISHED' AND started_at >= #{from}
            """)
    Map<String, Object> overview(@Param("userId") Long userId, @Param("from") LocalDateTime from);

    @Select("""
            SELECT COUNT(*)
            FROM workout_set ws
            JOIN workout_session s ON ws.session_id = s.id
            WHERE s.user_id = #{userId} AND s.status = 'FINISHED' AND s.started_at >= #{from}
            """)
    long totalSets(@Param("userId") Long userId, @Param("from") LocalDateTime from);

    @Select("""
            SELECT DATE_FORMAT(started_at, '%Y-%m-%d') AS date,
                   COALESCE(SUM(total_volume), 0) AS volume
            FROM workout_session
            WHERE user_id = #{userId} AND status = 'FINISHED' AND started_at >= #{from}
            GROUP BY DATE_FORMAT(started_at, '%Y-%m-%d')
            ORDER BY date
            """)
    List<Map<String, Object>> volumeByDay(@Param("userId") Long userId, @Param("from") LocalDateTime from);

    @Select("""
            SELECT e.primary_muscle AS muscle,
                   COUNT(*) AS sets,
                   COALESCE(SUM(ws.weight_kg * ws.reps), 0) AS volume
            FROM workout_set ws
            JOIN workout_session s ON ws.session_id = s.id
            JOIN exercise e ON ws.exercise_id = e.id
            WHERE s.user_id = #{userId} AND s.status = 'FINISHED' AND s.started_at >= #{from}
              AND ws.is_warmup = 0
            GROUP BY e.primary_muscle
            ORDER BY volume DESC
            """)
    List<Map<String, Object>> muscleDistribution(@Param("userId") Long userId, @Param("from") LocalDateTime from);

    @Select("""
            SELECT DATE_FORMAT(s.started_at, '%Y-%m-%d') AS date,
                   MAX(ws.weight_kg) AS maxWeight,
                   MAX(ROUND(ws.weight_kg * (1 + ws.reps / 30), 1)) AS est1rm,
                   COALESCE(SUM(ws.weight_kg * ws.reps), 0) AS volume,
                   COUNT(*) AS sets
            FROM workout_set ws
            JOIN workout_session s ON ws.session_id = s.id
            WHERE s.user_id = #{userId} AND s.status = 'FINISHED'
              AND ws.exercise_id = #{exerciseId} AND ws.is_warmup = 0
            GROUP BY DATE_FORMAT(s.started_at, '%Y-%m-%d')
            ORDER BY date
            """)
    List<Map<String, Object>> exerciseHistory(@Param("userId") Long userId, @Param("exerciseId") Long exerciseId);

    @Select("""
            SELECT ws.exercise_id AS exerciseId,
                   e.name AS name,
                   ws.weight_kg AS weightKg,
                   ws.reps AS reps,
                   DATE_FORMAT(s.started_at, '%Y-%m-%d') AS date
            FROM workout_set ws
            JOIN workout_session s ON ws.session_id = s.id
            JOIN exercise e ON ws.exercise_id = e.id
            WHERE s.user_id = #{userId} AND s.status = 'FINISHED' AND ws.is_warmup = 0
            ORDER BY ws.exercise_id, ws.weight_kg DESC, ws.reps DESC, s.started_at ASC
            """)
    List<Map<String, Object>> prRows(@Param("userId") Long userId);
}
