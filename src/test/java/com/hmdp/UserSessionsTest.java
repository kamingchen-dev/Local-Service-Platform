package com.hmdp;

import com.hmdp.dto.UserDTO;
import com.hmdp.properties.JwtProperties;
import com.hmdp.service.UserSessions;
import com.hmdp.utils.JwtClaimsConstant;
import com.hmdp.utils.PasswordEncoder;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class UserSessionsTest {
    @Test
    @SuppressWarnings("unchecked")
    void signedInTokenIsAcceptedAndLogoutRevokesIt() {
        JwtProperties settings = new JwtProperties();
        settings.setUserSecretKey("unit-test-only-session-key-with-40-characters");
        settings.setUserTtl(60_000);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        UserSessions service = new UserSessions(redis, settings);
        UserDTO user = new UserDTO();
        user.setId(42L);
        user.setNickName("Test member");

        String token = service.issue(user);
        Claims claims = service.authenticate("Bearer " + token);
        assertEquals("42", claims.get(JwtClaimsConstant.USER_ID).toString());
        String key = "user:session:revoked:" + claims.getId();
        service.revoke(claims);
        verify(values).set(eq(key), eq("1"), any(Duration.class));
        when(redis.hasKey(key)).thenReturn(true);
        assertThrows(IllegalArgumentException.class, () -> service.authenticate(token));
    }

    @Test
    void passwordEncoderAcceptsThePasswordUsedAtRegistration() {
        String encoded = PasswordEncoder.encode("example-test-password");
        assertTrue(PasswordEncoder.matches(encoded, "example-test-password"));
        assertFalse(PasswordEncoder.matches(encoded, "another-test-password"));
    }
}
