package com.localservice;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableAspectJAutoProxy(exposeProxy = true)
@EnableScheduling
@MapperScan("com.localservice.mapper")
@SpringBootApplication
public class LocalServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(LocalServiceApplication.class, args);
    }

}
