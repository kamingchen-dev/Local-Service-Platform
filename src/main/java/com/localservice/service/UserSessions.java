package com.localservice.service;

import com.localservice.dto.UserDTO;
import com.localservice.properties.JwtProperties;
import com.localservice.utils.JwtClaimsConstant;
import com.localservice.utils.JwtUtil;
import io.jsonwebtoken.Claims;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

@Service
public class UserSessions {
    public static final String AUTHENTICATED_TOKEN = "local-service.authenticated-claims";
    private final StringRedisTemplate redis;
    private final JwtProperties jwt;

    public UserSessions(StringRedisTemplate redis, JwtProperties jwt) {
        this.redis = redis;
        this.jwt = jwt;
    }

    public String issue(UserDTO user) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(JwtClaimsConstant.USER_ID, user.getId());
        claims.put(JwtClaimsConstant.NICK_NAME, user.getNickName());
        claims.put(JwtClaimsConstant.ICON_NAME, user.getIcon());
        return JwtUtil.createJWT(jwt.getUserSecretKey(), jwt.getUserTtl(), claims);
    }

    public Claims authenticate(String header) {
        String token = header.startsWith("Bearer ") ? header.substring(7) : header;
        Claims claims = JwtUtil.parseJWT(jwt.getUserSecretKey(), token);
        String id = claims.getId();
        if (!StringUtils.hasText(id) || Boolean.TRUE.equals(redis.hasKey(revocationKey(id)))) {
            throw new IllegalArgumentException("Session has expired");
        }
        return claims;
    }

    public void revoke(Claims claims) {
        long remaining = claims.getExpiration().getTime() - System.currentTimeMillis();
        if (remaining > 0) {
            redis.opsForValue().set(revocationKey(claims.getId()), "1", Duration.ofMillis(remaining));
        }
    }

    private String revocationKey(String id) {
        return "user:session:revoked:" + id;
    }
}
