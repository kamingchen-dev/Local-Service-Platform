package com.localservice.controller;

import cn.hutool.core.bean.BeanUtil;
import com.localservice.dto.LoginFormDTO;
import com.localservice.dto.Result;
import com.localservice.dto.UserDTO;
import com.localservice.entity.User;
import com.localservice.entity.UserInfo;
import com.localservice.limiter.annotation.RateLimiter;
import com.localservice.service.IUserInfoService;
import com.localservice.service.IUserService;
import com.localservice.service.UserSessions;
import com.localservice.utils.PublicEndpoint;
import com.localservice.utils.UserHolder;
import io.jsonwebtoken.Claims;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpSession;
import java.util.Collections;

@RestController
@RequestMapping("/user")
public class UserController {
    private final IUserService userService;
    private final IUserInfoService userInfoService;
    private final UserSessions sessions;
    private final boolean demo;

    public UserController(IUserService userService, IUserInfoService userInfoService, UserSessions sessions,
                          @Value("${localservice.demo.enabled:false}") boolean demo) {
        this.userService = userService;
        this.userInfoService = userInfoService;
        this.sessions = sessions;
        this.demo = demo;
    }

    @PublicEndpoint
    @GetMapping("/demo")
    public Result demo() {
        return Result.ok(Collections.singletonMap("enabled", demo));
    }

    @PublicEndpoint
    @PostMapping("/code")
    @RateLimiter(key = "user:code", limit = 12, window = 60, type = RateLimiter.LimitType.IP)
    public Result sendCode(@RequestParam("phone") String phone, HttpSession session) {
        return userService.sendCode(phone, session);
    }

    @PublicEndpoint
    @PostMapping("/login")
    @RateLimiter(key = "user:login", limit = 30, window = 60, type = RateLimiter.LimitType.IP)
    public Result login(@RequestBody LoginFormDTO form) {
        return userService.login(form);
    }

    @PublicEndpoint
    @PostMapping("/password/reset")
    @RateLimiter(key = "user:password", limit = 10, window = 60, type = RateLimiter.LimitType.IP)
    public Result resetPassword(@RequestBody LoginFormDTO form) {
        return userService.resetPassword(form);
    }

    @PostMapping("/logout")
    public Result logout(@RequestAttribute(UserSessions.AUTHENTICATED_TOKEN) Claims claims) {
        sessions.revoke(claims);
        return Result.ok();
    }

    @GetMapping("/me")
    public Result me() {
        return queryUserById(UserHolder.getUser().getId());
    }

    @PutMapping("/me")
    public Result rename(@RequestBody UserDTO request) {
        String name = request.getNickName() == null ? "" : request.getNickName().trim();
        if (name.isEmpty() || name.length() > 32) {
            return Result.fail("Enter a display name with 1 to 32 characters.");
        }
        userService.update().eq("id", UserHolder.getUser().getId()).set("nick_name", name).update();
        return me();
    }

    @PublicEndpoint
    @GetMapping("/info/{id}")
    public Result info(@PathVariable("id") Long userId) {
        UserInfo info = userInfoService.getById(userId);
        if (info != null) {
            info.setBirthday(null);
            info.setCreateTime(null);
            info.setUpdateTime(null);
        }
        return Result.ok(info);
    }

    @PublicEndpoint
    @GetMapping("/{id}")
    public Result queryUserById(@PathVariable Long id) {
        User user = userService.getById(id);
        return user == null ? Result.ok() : Result.ok(BeanUtil.copyProperties(user, UserDTO.class));
    }

    @PostMapping("/sign")
    public Result sign() {
        return userService.sign();
    }

    @PostMapping("/sign/count")
    public Result signCount() {
        return userService.signCount();
    }
}
