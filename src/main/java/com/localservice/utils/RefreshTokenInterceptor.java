package com.localservice.utils;

import cn.hutool.core.bean.BeanUtil;
import com.localservice.dto.UserDTO;
import com.localservice.service.UserSessions;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.springframework.util.StringUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

public class RefreshTokenInterceptor implements HandlerInterceptor {
    private final UserSessions sessions;

    public RefreshTokenInterceptor(UserSessions sessions) {
        this.sessions = sessions;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }
        String header = request.getHeader("Authorization");
        if (!StringUtils.hasText(header)) {
            return true;
        }
        try {
            Claims claims = sessions.authenticate(header);
            UserDTO user = BeanUtil.fillBeanWithMap(claims, new UserDTO(), false);
            if (user.getId() == null) {
                throw new IllegalArgumentException("Missing user identity");
            }
            request.setAttribute(UserSessions.AUTHENTICATED_TOKEN, claims);
            UserHolder.saveUser(user);
            return true;
        } catch (JwtException | IllegalArgumentException ex) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return false;
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        UserHolder.removeUser();
    }
}
