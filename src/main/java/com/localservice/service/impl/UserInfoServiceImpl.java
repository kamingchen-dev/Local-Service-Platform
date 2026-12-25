package com.localservice.service.impl;

import com.localservice.entity.UserInfo;
import com.localservice.mapper.UserInfoMapper;
import com.localservice.service.IUserInfoService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;

@Service
public class UserInfoServiceImpl extends ServiceImpl<UserInfoMapper, UserInfo> implements IUserInfoService {

}
