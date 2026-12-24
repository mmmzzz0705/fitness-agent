package com.fitness.mall.support;

import com.fitness.common.BusinessException;
import com.fitness.security.UserContext;
import com.fitness.user.User;
import com.fitness.user.UserMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 管理端接口鉴权：/api/v1/admin/** 需要数据库 user.role = ADMIN（不信任前端）。
 */
@Component
public class AdminRoleInterceptor implements HandlerInterceptor {

    private final UserMapper userMapper;

    public AdminRoleInterceptor(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Long userId = UserContext.userId();
        User user = userMapper.selectById(userId);
        if (user == null || !"ADMIN".equals(user.getRole())) {
            throw new BusinessException(403, "需要管理员权限");
        }
        return true;
    }
}
