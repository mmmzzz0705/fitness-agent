package com.fitness.exercise;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fitness.common.BusinessException;
import com.fitness.common.PageVO;
import com.fitness.exercise.dto.ExerciseRequest;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ExerciseService {

    private final ExerciseMapper exerciseMapper;

    public ExerciseService(ExerciseMapper exerciseMapper) {
        this.exerciseMapper = exerciseMapper;
    }

    public PageVO<Exercise> page(Long userId, String bodyPart, String subMuscle,
                                 String equipment, String keyword, long page, long size) {
        LambdaQueryWrapper<Exercise> qw = new LambdaQueryWrapper<>();
        qw.and(w -> w.eq(Exercise::getIsCustom, 0).or().eq(Exercise::getCreatedBy, userId));
        if (bodyPart != null && !bodyPart.isBlank()) {
            qw.eq(Exercise::getBodyPart, bodyPart);
        }
        if (subMuscle != null && !subMuscle.isBlank()) {
            qw.eq(Exercise::getSubMuscle, subMuscle);
        }
        if (equipment != null && !equipment.isBlank()) {
            qw.eq(Exercise::getEquipment, equipment);
        }
        if (keyword != null && !keyword.isBlank()) {
            qw.and(w -> w.like(Exercise::getName, keyword).or().like(Exercise::getNameEn, keyword));
        }
        qw.orderByAsc(Exercise::getBodyPart).orderByAsc(Exercise::getSubMuscle).orderByAsc(Exercise::getName);
        Page<Exercise> p = exerciseMapper.selectPage(new Page<>(page, size), qw);
        return new PageVO<>(p.getRecords(), p.getTotal(), page, size);
    }

    /** 供"添加动作"弹窗使用：按大类+子类分组，仅返回轻量字段 */
    public List<Map<String, Object>> picker(Long userId, String keyword) {
        String kw = (keyword == null || keyword.isBlank()) ? null : keyword.trim();
        List<Map<String, Object>> rows = exerciseMapper.pickerRows(userId, kw);
        Map<String, List<Map<String, Object>>> groups = new LinkedHashMap<>();
        Map<String, String[]> meta = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String big = String.valueOf(row.getOrDefault("bodyPart", "其他"));
            String sub = String.valueOf(row.getOrDefault("subMuscle", "其他"));
            String key = big + " · " + sub;
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
            meta.putIfAbsent(key, new String[]{big, sub});
        }
        List<Map<String, Object>> result = new ArrayList<>();
        groups.forEach((key, list) -> {
            Map<String, Object> g = new LinkedHashMap<>();
            g.put("title", key);
            g.put("bodyPart", meta.get(key)[0]);
            g.put("subMuscle", meta.get(key)[1]);
            g.put("list", list);
            result.add(g);
        });
        return result;
    }

    public Exercise get(Long id) {
        Exercise e = exerciseMapper.selectById(id);
        if (e == null) {
            throw new BusinessException(404, "动作不存在");
        }
        return e;
    }

    public Exercise create(Long userId, ExerciseRequest req) {
        Exercise e = new Exercise();
        apply(e, req);
        e.setIsCustom(1);
        e.setCreatedBy(userId);
        exerciseMapper.insert(e);
        return e;
    }

    public Exercise update(Long userId, Long id, ExerciseRequest req) {
        Exercise e = requireOwned(userId, id);
        apply(e, req);
        exerciseMapper.updateById(e);
        return e;
    }

    public void delete(Long userId, Long id) {
        requireOwned(userId, id);
        exerciseMapper.deleteById(id);
    }

    private Exercise requireOwned(Long userId, Long id) {
        Exercise e = exerciseMapper.selectById(id);
        if (e == null) {
            throw new BusinessException(404, "动作不存在");
        }
        if (e.getIsCustom() == null || e.getIsCustom() != 1 || !userId.equals(e.getCreatedBy())) {
            throw new BusinessException(403, "只能修改自己创建的动作");
        }
        return e;
    }

    private void apply(Exercise e, ExerciseRequest req) {
        e.setName(req.name());
        e.setNameEn(req.name());
        e.setPrimaryMuscle(req.primaryMuscle());
        e.setSecondaryMuscles(req.secondaryMuscles());
        e.setBodyPart(req.bodyPart());
        e.setSubMuscle(req.subMuscle());
        e.setEquipment(req.equipment());
        e.setCategory(req.category() == null ? "strength" : req.category());
        e.setDifficulty(req.difficulty());
        e.setInstructions(req.instructions());
        e.setTips(req.tips());
        e.setImageUrl(req.imageUrl());
        e.setVideoUrl(req.videoUrl());
    }
}
