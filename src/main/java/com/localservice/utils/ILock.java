package com.localservice.utils;

public interface ILock {
    boolean tryLock(long timeoutSec);

    void unlock();
}
