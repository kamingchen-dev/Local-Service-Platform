package com.localservice.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.localservice.dto.LoginFormDTO;
import com.localservice.dto.Result;
import com.localservice.dto.UserDTO;
import com.localservice.entity.User;
import com.localservice.mapper.UserMapper;
import com.localservice.service.IUserService;
import com.localservice.service.UserSessions;
import com.localservice.utils.PasswordEncoder;
import com.localservice.utils.RegexUtils;
import com.localservice.utils.UserHolder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.connection.BitFieldSubCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import static com.localservice.utils.RedisConstants.LOGIN_CODE_KEY;
import static com.localservice.utils.RedisConstants.LOGIN_CODE_TTL;
import static com.localservice.utils.RedisConstants.USER_SIGN_KEY;

@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements IUserService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern(":yyyyMM");
    private static final DefaultRedisScript<Long> CONSUME_CODE = new DefaultRedisScript<>();

    static {
        CONSUME_CODE.setLocation(new ClassPathResource("unlock.lua"));
        CONSUME_CODE.setResultType(Long.class);
    }

    private final StringRedisTemplate redis;
    private final UserSessions sessions;
    private final boolean demo;

    public UserServiceImpl(StringRedisTemplate redis, UserSessions sessions,
                           @Value("${localservice.demo.enabled:false}") boolean demo) {
        this.redis = redis;
        this.sessions = sessions;
        this.demo = demo;
    }

    @Override
    public Result sendCode(String phone, HttpSession session) {
        if (RegexUtils.isPhoneInvalid(phone)) {
            return Result.fail("Enter a valid phone number.");
        }
        if (!Boolean.TRUE.equals(redis.opsForValue()
                .setIfAbsent("login:code:wait:" + phone, "1", 15, TimeUnit.SECONDS))) {
            return Result.fail("Wait 15 seconds before requesting another code.");
        }
        String code = String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
        redis.opsForValue().set(LOGIN_CODE_KEY + phone, code, LOGIN_CODE_TTL, TimeUnit.MINUTES);
        if (demo && phone.matches("55501[0-9]{3}")) {
            return Result.ok(Collections.singletonMap("demoCode", code));
        }
        return Result.ok();
    }

    @Override
    public Result login(LoginFormDTO loginForm) {
        String phone = loginForm.getPhone();
        if (RegexUtils.isPhoneInvalid(phone)) {
            return Result.fail("Enter a valid phone number.");
        }

        User user;
        if (StringUtils.hasText(loginForm.getCode())) {
            if (!consumeCode(phone, loginForm.getCode())) {
                return Result.fail("The verification code is invalid or has expired.");
            }
            user = findByPhone(phone);
            if (user == null) {
                user = createUserWithPhone(phone);
            }
        } else {
            user = findByPhone(phone);
            if (user == null || !PasswordEncoder.matches(user.getPassword(), loginForm.getPassword())) {
                return Result.fail("The phone number or password is incorrect.");
            }
            if (!user.getPassword().startsWith("$2")) {
                update().eq("id", user.getId()).eq("password", user.getPassword())
                        .set("password", PasswordEncoder.encode(loginForm.getPassword())).update();
            }
        }
        return Result.ok(sessions.issue(BeanUtil.copyProperties(user, UserDTO.class)));
    }

    @Override
    public Result resetPassword(LoginFormDTO form) {
        if (RegexUtils.isPhoneInvalid(form.getPhone())) {
            return Result.fail("Enter a valid phone number.");
        }
        String password = form.getPassword();
        if (password == null || password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            return Result.fail("Enter a password of at least 12 characters and at most 72 bytes.");
        }
        if (!consumeCode(form.getPhone(), form.getCode())) {
            return Result.fail("The verification code is invalid or has expired.");
        }
        User user = findByPhone(form.getPhone());
        if (user == null) {
            user = createUserWithPhone(form.getPhone());
        }
        update().eq("id", user.getId()).set("password", PasswordEncoder.encode(password)).update();
        return Result.ok();
    }

    @Override
    public Result sign() {
        LocalDate today = LocalDate.now();
        redis.opsForValue().setBit(signKey(today), today.getDayOfMonth() - 1, true);
        return signCount();
    }

    @Override
    public Result signCount() {
        LocalDate date = LocalDate.now();
        int total = 0;
        for (;;) {
            int days = date.getDayOfMonth();
            List<Long> bits = redis.opsForValue().bitField(signKey(date),
                    BitFieldSubCommands.create().get(BitFieldSubCommands.BitFieldType.unsigned(days)).valueAt(0));
            long value = bits == null || bits.isEmpty() || bits.get(0) == null ? 0 : bits.get(0);
            int streak = Long.numberOfTrailingZeros(~value);
            total += streak;
            if (streak < days) {
                return Result.ok(total);
            }
            date = date.withDayOfMonth(1).minusDays(1);
        }
    }

    private String signKey(LocalDate date) {
        return USER_SIGN_KEY + UserHolder.getUser().getId() + date.format(MONTH);
    }

    private boolean consumeCode(String phone, String code) {
        return code != null && code.matches("[0-9]{6}") && Long.valueOf(1).equals(
                redis.execute(CONSUME_CODE, Collections.singletonList(LOGIN_CODE_KEY + phone), code));
    }

    private User findByPhone(String phone) {
        return query().eq("phone", phone).one();
    }

    private User createUserWithPhone(String phone) {
        User user = new User();
        user.setPhone(phone);
        user.setNickName("Member " + phone.substring(phone.length() - 4));
        try {
            save(user);
            return user;
        } catch (DuplicateKeyException ex) {
            return findByPhone(phone);
        }
    }
}
