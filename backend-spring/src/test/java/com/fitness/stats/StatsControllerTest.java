package com.fitness.stats;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StatsControllerTest {

    @Test
    void epleyOneRepMax() {
        Map<String, Object> row = new HashMap<>();
        row.put("weightKg", new java.math.BigDecimal("62.50"));
        row.put("reps", 8);
        StatsController.addEst1rm(row);
        // 62.5 * (1 + 8/30) = 79.166... -> 79.2
        assertEquals(79.2, (Double) row.get("est1rm"), 0.001);
    }

    @Test
    void oneRepMaxAtSingleRepEqualsWeight() {
        Map<String, Object> row = new HashMap<>();
        row.put("weightKg", 100.0);
        row.put("reps", 1);
        StatsController.addEst1rm(row);
        assertEquals(103.3, (Double) row.get("est1rm"), 0.001);
    }
}
