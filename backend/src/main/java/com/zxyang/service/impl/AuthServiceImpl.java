package com.zxyang.service.impl;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.zxyang.mapper.UserMapper;
import com.zxyang.pojo.LoginDTO;
import com.zxyang.pojo.User;
import com.zxyang.service.AuthService;

import lombok.extern.slf4j.Slf4j;

/**
 * 认证相关业务实现
 */
@Slf4j
@Service
public class AuthServiceImpl implements AuthService {

    @Autowired
    private UserMapper userMapper;

    @Override
    public Map<String, Object> login(LoginDTO loginDTO) {
        log.info("AuthService 登录校验，username={}", loginDTO.getUsername());

        String username = loginDTO.getUsername();
        String password = loginDTO.getPassword();

        // 1. 根据用户名查询用户
        User user = userMapper.getByUsername(username);
        if (user == null) {
            return null;
        }

        // 2. 校验密码（当前为明文对比，后续可改为加密）
        if (!Objects.equals(user.getPassword(), password)) {
            return null;
        }

        // 3. 登录成功，生成 token 等信息返回
        Map<String, Object> data = new HashMap<>();
        data.put("token", UUID.randomUUID().toString());
        data.put("username", user.getUsername());
        data.put("userId", user.getId());

        return data;
    }
}

