package com.localservice;

import com.localservice.controller.UserController;
import com.localservice.dto.LoginFormDTO;
import com.localservice.limiter.annotation.RateLimiter;
import com.localservice.limiter.aop.RateLimiterAspect;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.reflect.Method;
import java.util.Collections;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RateLimiterAspectTest {
    @Test
    void ipBucketUsesTheAddressProvidedByTheServletContainer() throws NoSuchMethodException {
        Method login = UserController.class.getMethod("login", LoginFormDTO.class);
        MethodSignature signature = mock(MethodSignature.class);
        when(signature.getMethod()).thenReturn(login);
        JoinPoint point = mock(JoinPoint.class);
        when(point.getSignature()).thenReturn(signature);

        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        RateLimiterAspect limiter = new RateLimiterAspect();
        ReflectionTestUtils.setField(limiter, "stringRedisTemplate", redis);
        String bucket = "user:login" + UserController.class.getName() + ":login:IP:192.0.2.4";
        when(redis.execute(any(DefaultRedisScript.class), eq(Collections.singletonList(bucket)),
                eq("60"), eq("30"), anyString(), anyString())).thenReturn(1L);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("192.0.2.4");
        request.addHeader("X-Forwarded-For", "192.0.2.8");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try {
            limiter.doBefore(point, login.getAnnotation(RateLimiter.class));
            verify(redis).execute(any(DefaultRedisScript.class), eq(Collections.singletonList(bucket)),
                    eq("60"), eq("30"), anyString(), anyString());
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }
}
