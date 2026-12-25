package com.localservice.utils;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

public final class PasswordEncoder {
    private static final BCryptPasswordEncoder BCRYPT = new BCryptPasswordEncoder();

    private PasswordEncoder() {
    }

    public static String encode(String password) {
        return BCRYPT.encode(password);
    }

    public static boolean matches(String encodedPassword, String rawPassword) {
        if (encodedPassword == null || rawPassword == null
                || rawPassword.getBytes(StandardCharsets.UTF_8).length > 72) {
            return false;
        }
        if (encodedPassword.startsWith("$2")) {
            return BCRYPT.matches(rawPassword, encodedPassword);
        }
        int separator = encodedPassword.indexOf('@');
        if (separator < 1) {
            return false;
        }
        String salt = encodedPassword.substring(0, separator);
        String previousHash = DigestUtils.md5DigestAsHex((rawPassword + salt).getBytes(StandardCharsets.UTF_8));
        return MessageDigest.isEqual(previousHash.getBytes(StandardCharsets.US_ASCII),
                encodedPassword.substring(separator + 1).getBytes(StandardCharsets.US_ASCII));
    }
}
