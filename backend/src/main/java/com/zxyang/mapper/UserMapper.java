package com.zxyang.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.zxyang.pojo.User;

/**
 * 用户表操作
 */
@Mapper
public interface UserMapper {

    /**
     * 根据用户名查询用户
     *
     * @param username 用户名
     * @return 用户信息，查不到时返回 null
     */
    User getByUsername(String username);

    /**
     * 根据ID查询用户
     */
    User getById(Integer id);

    /**
     * 更新用户信息
     */
    void update(User user);
}
