package com.zxyang.mapper;

import java.time.LocalDateTime;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.zxyang.pojo.User;

/**
 * User mapper.
 */
@Mapper
public interface UserMapper {

    /**
     * Find user by username.
     */
    User getByUsername(String username);

    /**
     * Find user by id.
     */
    User getById(Integer id);

    /**
     * Insert a new user.
     */
    void insert(User user);

    /**
     * Update user info.
     */
    void update(User user);

    /**
     * Update the user's last model refresh timestamp.
     */
    void updateLastModelRefreshTime(@Param("userId") Integer userId,
                                    @Param("refreshTime") LocalDateTime refreshTime);
}
