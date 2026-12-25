package com.localservice.limiter.annotation;

import java.lang.annotation.*;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RateLimiter {
    String key() default "rate_limit";
    int window() default 10;
    int limit() default 20;
    String message() default "The system is busy. Please try again later.";
    LimitType type() default LimitType.METHOD;

    enum LimitType {
        IP,
        USER,
        METHOD
    }
}
