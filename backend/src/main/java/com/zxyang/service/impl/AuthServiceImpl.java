package com.zxyang.service.impl;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.zxyang.mapper.UserMapper;
import com.zxyang.pojo.LoginDTO;
import com.zxyang.pojo.RegisterDTO;
import com.zxyang.pojo.User;
import com.zxyang.service.AuthService;

import lombok.extern.slf4j.Slf4j;

/**
 * Authentication service implementation.
 */
@Slf4j
@Service
public class AuthServiceImpl implements AuthService {

    @Autowired
    private UserMapper userMapper;

    @Override
    public Map<String, Object> login(LoginDTO loginDTO) {
        String username = normalizeUsername(loginDTO == null ? null : loginDTO.getUsername());
        String password = normalizePassword(loginDTO == null ? null : loginDTO.getPassword());
        log.info("AuthService login, username={}", username);

        if (username == null || password == null) {
            return null;
        }

        User user = userMapper.getByUsername(username);
        if (user == null) {
            return null;
        }

        if (!Objects.equals(user.getPassword(), password)) {
            return null;
        }

        return buildAuthResult(user);
    }

    @Override
    public Map<String, Object> register(RegisterDTO registerDTO) {
        String username = normalizeUsername(registerDTO == null ? null : registerDTO.getUsername());
        String password = normalizePassword(registerDTO == null ? null : registerDTO.getPassword());
        log.info("AuthService register, username={}", username);

        if (username == null) {
            throw new IllegalArgumentException("用户名不能为空");
        }
        if (password == null) {
            throw new IllegalArgumentException("密码不能为空");
        }
        if (username.length() < 3 || username.length() > 32) {
            throw new IllegalArgumentException("用户名长度需为 3 到 32 位");
        }
        if (password.length() < 6 || password.length() > 64) {
            throw new IllegalArgumentException("密码长度需为 6 到 64 位");
        }
        if (userMapper.getByUsername(username) != null) {
            throw new IllegalArgumentException("用户名已存在");
        }

        User user = new User();
        user.setUsername(username);
        user.setPassword(password);
        // Some existing databases keep gender as NOT NULL, so new accounts
        // default to "0" (unknown / not provided) during registration.
        user.setGender("0");

        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException e) {
            throw new IllegalArgumentException("用户名已存在");
        }

        return buildAuthResult(user);
    }

    private Map<String, Object> buildAuthResult(User user) {
        Map<String, Object> data = new HashMap<>();
        data.put("token", UUID.randomUUID().toString());
        data.put("username", user.getUsername());
        data.put("userId", user.getId());
        return data;
    }

    private String normalizeUsername(String username) {
        if (username == null) {
            return null;
        }
        String value = username.trim();
        return value.isEmpty() ? null : value;
    }

    private String normalizePassword(String password) {
        if (password == null) {
            return null;
        }
        return password.isBlank() ? null : password;
    }
}
