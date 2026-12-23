package com.fitness.internal;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** 校验 Python Agent 访问 /internal/** 时携带的内部 token */
@Component
public class InternalTokenFilter extends OncePerRequestFilter {

    private final String expected;

    public InternalTokenFilter(@Value("${fitness.internal.token}") String expected) {
        this.expected = expected;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        if (request.getRequestURI().startsWith("/internal/")) {
            String token = request.getHeader("X-Internal-Token");
            if (!expected.equals(token)) {
                response.setStatus(401);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"code\":401,\"message\":\"invalid internal token\",\"data\":null}");
                return;
            }
        }
        filterChain.doFilter(request, response);
    }
}
