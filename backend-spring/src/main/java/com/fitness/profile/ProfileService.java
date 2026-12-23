package com.fitness.profile;

import com.fitness.profile.dto.ProfileRequest;
import org.springframework.stereotype.Service;

@Service
public class ProfileService {

    private final UserProfileMapper mapper;

    public ProfileService(UserProfileMapper mapper) {
        this.mapper = mapper;
    }

    public UserProfile get(Long userId) {
        UserProfile p = mapper.selectById(userId);
        if (p == null) {
            p = new UserProfile();
            p.setUserId(userId);
        }
        return p;
    }

    /** 只更新非 null 字段，方便 Agent 做局部画像更新 */
    public UserProfile update(Long userId, ProfileRequest req) {
        UserProfile p = mapper.selectById(userId);
        boolean isNew = p == null;
        if (isNew) {
            p = new UserProfile();
            p.setUserId(userId);
        }
        if (req.goal() != null) {
            p.setGoal(req.goal());
        }
        if (req.gender() != null) {
            p.setGender(req.gender());
        }
        if (req.birthYear() != null) {
            p.setBirthYear(req.birthYear());
        }
        if (req.heightCm() != null) {
            p.setHeightCm(req.heightCm());
        }
        if (req.weightKg() != null) {
            p.setWeightKg(req.weightKg());
        }
        if (req.experienceLevel() != null) {
            p.setExperienceLevel(req.experienceLevel());
        }
        if (req.weeklyFrequency() != null) {
            p.setWeeklyFrequency(req.weeklyFrequency());
        }
        if (req.equipment() != null) {
            p.setEquipment(req.equipment());
        }
        if (req.injuries() != null) {
            p.setInjuries(req.injuries());
        }
        if (req.preferences() != null) {
            p.setPreferences(req.preferences());
        }
        if (req.dailyCalories() != null) {
            p.setDailyCalories(req.dailyCalories());
        }
        if (req.proteinG() != null) {
            p.setProteinG(req.proteinG());
        }
        if (req.carbsG() != null) {
            p.setCarbsG(req.carbsG());
        }
        if (req.fatG() != null) {
            p.setFatG(req.fatG());
        }
        if (isNew) {
            mapper.insert(p);
        } else {
            mapper.updateById(p);
        }
        return mapper.selectById(userId);
    }
}
