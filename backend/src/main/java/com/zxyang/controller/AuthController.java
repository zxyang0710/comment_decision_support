package com.zxyang.controller;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.zxyang.pojo.LoginDTO;
import com.zxyang.pojo.RegisterDTO;
import com.zxyang.pojo.Result;
import com.zxyang.service.AuthService;

import lombok.extern.slf4j.Slf4j;

/**
 * Authentication endpoints.
 */
@Slf4j
@RestController
public class AuthController {

    @Autowired
    private AuthService authService;

    @PostMapping("/login")
    public Result login(@RequestBody LoginDTO loginDTO) {
        log.info("user login attempt, username={}", loginDTO.getUsername());

        Map<String, Object> data = authService.login(loginDTO);
        if (data == null) {
            return Result.error("用户名或密码错误");
        }

        return Result.success(data);
    }

    @PostMapping("/register")
    public Result register(@RequestBody RegisterDTO registerDTO) {
        log.info("user register attempt, username={}", registerDTO.getUsername());

        try {
            return Result.success(authService.register(registerDTO));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }
}
