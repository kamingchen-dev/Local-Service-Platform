package com.localservice.config;

import com.localservice.dto.Result;
import com.localservice.limiter.exception.RateLimitException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@RestControllerAdvice
public class WebExceptionAdvice {

    @ExceptionHandler({IllegalArgumentException.class, RateLimitException.class})
    public Result handleInvalidRequest(RuntimeException ex) {
        return Result.fail(ex.getMessage());
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public Result handleLargeUpload() {
        return Result.fail("Choose an image up to 5 MB.");
    }

    @ExceptionHandler(RuntimeException.class)
    public Result handleRuntimeException(RuntimeException e) {
        log.error("Unhandled runtime exception", e);
        return Result.fail("Internal server error");
    }
}
