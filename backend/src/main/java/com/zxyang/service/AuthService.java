package com.zxyang.service;

import java.util.Map;

import com.zxyang.pojo.LoginDTO;
import com.zxyang.pojo.RegisterDTO;

/**
 * Authentication service.
 */
public interface AuthService {

    /**
     * Validate login credentials.
     */
    Map<String, Object> login(LoginDTO loginDTO);

    /**
     * Register a new user and return auth info.
     */
    Map<String, Object> register(RegisterDTO registerDTO);
}
