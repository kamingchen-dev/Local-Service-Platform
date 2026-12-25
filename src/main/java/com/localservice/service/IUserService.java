package com.localservice.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.localservice.dto.LoginFormDTO;
import com.localservice.dto.Result;
import com.localservice.entity.User;

import javax.servlet.http.HttpSession;

public interface IUserService extends IService<User> {

    Result sendCode(String phone, HttpSession session);

    Result login(LoginFormDTO loginForm);

    Result resetPassword(LoginFormDTO form);

    Result sign();

    Result signCount();
}
