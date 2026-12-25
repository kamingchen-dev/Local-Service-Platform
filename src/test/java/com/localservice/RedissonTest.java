package com.localservice;

import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.boot.test.context.SpringBootTest;

import javax.annotation.Resource;
import java.util.concurrent.TimeUnit;

@Slf4j
@EnabledIfEnvironmentVariable(named = "RUN_MANUAL_DEMOS", matches = "true")
@SpringBootTest
class RedissonTest {

    @Resource
    private RedissonClient redissonClient;

    private RLock lock;

    @BeforeEach
    void setUp() {
        lock = redissonClient.getLock("order");
    }

    @Test
    void method1() throws InterruptedException {
        boolean isLock = lock.tryLock(1L, TimeUnit.SECONDS);
        if (!isLock) {
            log.warn("Outer lock acquisition timed out, lockName=order");
            return;
        }
        try {
            log.debug("Outer lock acquired, lockName=order");
            method2();
            log.debug("Executing outer critical section, lockName=order");
        } finally {
            log.debug("Releasing outer lock, lockName=order");
            lock.unlock();
        }
    }
    void method2() {
        boolean isLock = lock.tryLock();
        if (!isLock) {
            log.warn("Reentrant lock acquisition failed, lockName=order");
            return;
        }
        try {
            log.debug("Reentrant lock acquired, lockName=order");
            log.debug("Executing nested critical section, lockName=order");
        } finally {
            log.debug("Releasing reentrant lock, lockName=order");
            lock.unlock();
        }
    }
}
