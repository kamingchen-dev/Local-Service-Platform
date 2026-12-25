package com.localservice.utils;

import com.localservice.dto.UserDTO;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

public class LoginInterceptor implements HandlerInterceptor {
    private final long managerId;

    public LoginInterceptor(long managerId) {
        this.managerId = managerId;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }
        HandlerMethod method = (HandlerMethod) handler;
        if (!method.getBeanType().getPackage().getName().startsWith("com.localservice.controller")
                || method.hasMethodAnnotation(PublicEndpoint.class)) {
            return true;
        }

        UserDTO user = UserHolder.getUser();
        if (user == null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return false;
        }
        if (method.hasMethodAnnotation(ManagerEndpoint.class) && user.getId() != managerId) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return false;
        }
        return true;
    }
}
