package com.zxyang.service;

import java.util.Map;

import com.zxyang.pojo.LoginDTO;

/**
 * 认证相关业务接口
 */
public interface AuthService {

    /**
     * 登录校验
     *
     * @param loginDTO 登录参数
     * @return 登录成功返回包含 token、username 等信息的 Map；失败返回 null
     */
    Map<String, Object> login(LoginDTO loginDTO);
}

