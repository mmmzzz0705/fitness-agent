package com.fitness.profile;

import com.fitness.common.Result;
import com.fitness.profile.dto.ProfileRequest;
import com.fitness.security.UserContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/profile")
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping
    public Result<UserProfile> get() {
        return Result.ok(profileService.get(UserContext.userId()));
    }

    @PutMapping
    public Result<UserProfile> update(@jakarta.validation.Valid @RequestBody ProfileRequest req) {
        return Result.ok(profileService.update(UserContext.userId(), req));
    }
}
