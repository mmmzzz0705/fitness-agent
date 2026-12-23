package com.fitness.exercise;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fitness.common.BusinessException;
import com.fitness.common.PageVO;
import com.fitness.exercise.dto.ExerciseRequest;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ExerciseService {

    /** 器械大类 → 具体 equipment 值（与前端 constants.js EQUIPMENT_GROUPS 保持一致） */
    private static final Map<String, List<String>> EQUIPMENT_GROUPS = Map.of(
            "bodyweight", List.of("徒手"),
            "dumbbell", List.of("哑铃"),
            "barbell", List.of("杠铃", "曲杆杠铃", "奥杆", "六角杠铃"),
            "machine", List.of("器械", "史密斯机", "锤式器械", "辅助"),
            "cable", List.of("绳索"),
            "band", List.of("弹力带", "阻力带"),
            "kettlebell", List.of("壶铃"),
            "cardio", List.of("椭圆机", "动感单车", "踏步机", "上肢功率车", "滑雪机"),
            "other", List.of("负重", "瑞士球", "雪橇机", "药球", "爬绳", "滚轮", "腹肌轮", "波速球", "轮胎")
    );

    private final ExerciseMapper exerciseMapper;

    public ExerciseService(ExerciseMapper exerciseMapper) {
        this.exerciseMapper = exerciseMapper;
    }

    public PageVO<Exercise> page(Long userId, String bodyPart, String subMuscle,
                                 String equipment, String equipmentGroup, String keyword, long page, long size) {
        long safePage = Math.max(1, page);
        long safeSize = Math.max(1, Math.min(size, 100));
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
        } else if (equipmentGroup != null && !equipmentGroup.isBlank()) {
            List<String> items = EQUIPMENT_GROUPS.get(equipmentGroup);
            if (items != null) {
                qw.in(Exercise::getEquipment, items);
            }
        }
        if (keyword != null && !keyword.isBlank()) {
            qw.and(w -> w.like(Exercise::getName, keyword).or().like(Exercise::getNameEn, keyword));
        }
        qw.orderByAsc(Exercise::getBodyPart).orderByAsc(Exercise::getSubMuscle).orderByAsc(Exercise::getName);
        Page<Exercise> p = exerciseMapper.selectPage(new Page<>(safePage, safeSize), qw);
        return new PageVO<>(p.getRecords(), p.getTotal(), safePage, safeSize);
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

    /**
     * 更换动作推荐：优先同子肌群，其次同器械/同器械大类，再次同大类部位。
     * 返回轻量字段，供训练页「更换动作」弹窗使用。
     */
    public List<Map<String, Object>> alternatives(Long userId, Long id, int limit) {
        Exercise cur = exerciseMapper.selectById(id);
        if (cur == null) {
            throw new BusinessException(404, "动作不存在");
        }
        if (cur.getIsCustom() != null && cur.getIsCustom() == 1 && !userId.equals(cur.getCreatedBy())) {
            throw new BusinessException(403, "无权访问该动作");
        }
        String bodyPart = cur.getBodyPart();
        if (bodyPart == null || bodyPart.isBlank()) {
            return List.of();
        }
        int max = Math.max(1, Math.min(limit, 30));
        List<Exercise> rows = exerciseMapper.selectList(new LambdaQueryWrapper<Exercise>()
                .and(w -> w.eq(Exercise::getIsCustom, 0).or().eq(Exercise::getCreatedBy, userId))
                .eq(Exercise::getBodyPart, bodyPart)
                .ne(Exercise::getId, id));
        String curGroup = equipmentGroupKey(cur.getEquipment());
        Comparator<Exercise> byScore = Comparator.comparingInt((Exercise e) -> scoreAlternative(cur, curGroup, e)).reversed();
        rows.sort(byScore.thenComparing(e -> e.getName() == null ? "" : e.getName()));

        List<Map<String, Object>> result = new ArrayList<>();
        for (Exercise e : rows) {
            if (result.size() >= max) {
                break;
            }
            boolean sameSub = cur.getSubMuscle() != null && cur.getSubMuscle().equals(e.getSubMuscle());
            boolean sameEquip = cur.getEquipment() != null && cur.getEquipment().equals(e.getEquipment());
            String match = sameSub ? (sameEquip ? "同肌群 · 同器械" : "同肌群") : "同部位";
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", e.getId());
            row.put("name", e.getName());
            row.put("nameEn", e.getNameEn());
            row.put("primaryMuscle", e.getPrimaryMuscle());
            row.put("bodyPart", e.getBodyPart());
            row.put("subMuscle", e.getSubMuscle());
            row.put("equipment", e.getEquipment());
            row.put("imageUrl", e.getImageUrl());
            row.put("match", match);
            result.add(row);
        }
        return result;
    }

    private static int scoreAlternative(Exercise cur, String curGroup, Exercise e) {
        int score = 0;
        if (cur.getSubMuscle() != null && cur.getSubMuscle().equals(e.getSubMuscle())) {
            score += 4;
        }
        if (cur.getEquipment() != null && cur.getEquipment().equals(e.getEquipment())) {
            score += 2;
        }
        String g = equipmentGroupKey(e.getEquipment());
        if (curGroup != null && curGroup.equals(g)) {
            score += 1;
        }
        return score;
    }

    private static String equipmentGroupKey(String equipment) {
        if (equipment == null) {
            return null;
        }
        for (Map.Entry<String, List<String>> entry : EQUIPMENT_GROUPS.entrySet()) {
            if (entry.getValue().contains(equipment)) {
                return entry.getKey();
            }
        }
        return null;
    }

    public Exercise get(Long userId, Long id) {
        Exercise e = exerciseMapper.selectById(id);
        if (e == null) {
            throw new BusinessException(404, "动作不存在");
        }
        if (e.getIsCustom() != null && e.getIsCustom() == 1 && !userId.equals(e.getCreatedBy())) {
            throw new BusinessException(403, "无权访问该动作");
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
