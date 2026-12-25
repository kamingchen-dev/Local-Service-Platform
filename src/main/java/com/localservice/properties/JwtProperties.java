package com.localservice.properties;

import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

@Component
@ConfigurationProperties(prefix = "localservice.jwt")
@Data
public class JwtProperties {
    private String userSecretKey;
    private long userTtl;
    @Value("${localservice.demo.enabled:false}")
    private boolean demo;

    @PostConstruct
    void validateKey() {
        if (demo && (userSecretKey == null || userSecretKey.isEmpty())) {
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            userSecretKey = Base64.getEncoder().encodeToString(random);
        }
        if (userSecretKey == null || userSecretKey.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("Set LOCAL_SERVICE_JWT_USER_SECRET_KEY to a secret of at least 32 bytes.");
        }
    }
}
